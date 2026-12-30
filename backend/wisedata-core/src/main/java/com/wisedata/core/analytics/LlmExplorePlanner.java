package com.wisedata.core.analytics;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.core.analytics.dto.AdHocMeasure;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.ExplorePlan;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.model.AiModelRegistry;
import com.wisedata.core.warehouse.WarehouseDatasetService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 规则探索失败后的兜底：数仓 Schema + 已发布语义摘要 → LLM 产出只读探索 SQL。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LlmExplorePlanner {

    private static final String SYSTEM = AskPlanPrompts.PLAN_SYSTEM + """

            本节点输出精简 JSON（exploreSqlOverride 优先）：
            {"datasetId":<Long>,"exploreSqlOverride":"<SELECT>","metricAlias":"","metricLabel":"","chartType":"table"}
            或 {"error":"原因"}
            """;

    private final AnalyticsProperties analyticsProperties;
    private final DatasetService datasetService;
    private final WarehouseDatasetService warehouseDatasetService;
    private final WarehouseCatalogFormatter warehouseCatalogFormatter;
    private final AiModelRegistry aiModelRegistry;
    private final ObjectMapper objectMapper;
    private final AskLlmCallSupport askLlmCallSupport;

    public Optional<ExplorePlan> tryPlan(String question, AnalyticsQuery previous) {
        if (!analyticsProperties.isExploreWithoutPublishedMetric()) {
            AskExploreTraceLog.plannerSkip("llm", "exploreWithoutPublishedMetric=false");
            return Optional.empty();
        }
        if (!analyticsProperties.isExploreLlmPlanner()) {
            AskExploreTraceLog.plannerSkip("llm", "exploreLlmPlanner=false");
            return Optional.empty();
        }
        if (!StringUtils.hasText(question)) {
            AskExploreTraceLog.plannerSkip("llm", "empty question");
            return Optional.empty();
        }
        String catalog = warehouseCatalogFormatter.formatForQuestion(question, Set.of());
        if (catalog.isBlank()) {
            AskExploreTraceLog.plannerMiss("llm", "empty warehouse catalog");
            return Optional.empty();
        }
        AskExploreTraceLog.llmRequest(catalog.length(), question.length());
        String raw;
        int timeoutSec = Math.max(5, analyticsProperties.getExploreLlmTimeoutSeconds());
        String dialect = warehouseDatasetService.warehouse().getDialect();
        String user = "数仓方言：" + (dialect == null ? "MYSQL" : dialect) + "\n\n数仓 catalog：\n"
                + catalog + "\n\n用户问题：\n" + question.trim();
        try {
            raw = askLlmCallSupport.call(() -> aiModelRegistry.getChatModel()
                            .call(new Prompt(List.of(new SystemMessage(SYSTEM), new UserMessage(user))))
                            .getResult().getOutput().getText(),
                    timeoutSec);
        } catch (TimeoutException e) {
            AskExploreTraceLog.llmFailed("timeout", "exceeded " + timeoutSec + "s");
            log.warn("llm explore planner timeout after {}s", timeoutSec);
            return Optional.empty();
        } catch (Exception e) {
            AskExploreTraceLog.llmFailed("chat", e.getMessage());
            log.warn("llm explore planner skipped: {}", e.getMessage());
            return Optional.empty();
        }
        AskExploreTraceLog.llmRawResponse(raw);
        return parseResponse(raw, question, previous);
    }

    private Optional<ExplorePlan> parseResponse(String raw, String question, AnalyticsQuery previous) {
        if (raw == null || raw.isBlank()) {
            AskExploreTraceLog.llmFailed("parse", "empty model output");
            return Optional.empty();
        }
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) {
            AskExploreTraceLog.llmFailed("parse", "no JSON object in response");
            return Optional.empty();
        }
        try {
            JsonNode root = objectMapper.readTree(raw.substring(start, end + 1));
            if (root.hasNonNull("error")) {
                String err = root.get("error").asText();
                AskExploreTraceLog.llmFailed("declined", err);
                log.info("llm explore declined: {}", err);
                return Optional.empty();
            }
            if (!root.hasNonNull("exploreSqlOverride") || !root.hasNonNull("datasetId")) {
                AskExploreTraceLog.llmFailed("parse", "missing datasetId or exploreSqlOverride");
                return Optional.empty();
            }
            long datasetId = root.get("datasetId").asLong();
            DsDataset ds = datasetService.getById(datasetId);
            if (ds == null) {
                AskExploreTraceLog.llmFailed("validate", "datasetId not found: " + datasetId);
                return Optional.empty();
            }
            String sql = AnalyticsSqlCompiler.assertExploreOverrideSql(root.get("exploreSqlOverride").asText());
            sql = ExploreSqlPrimaryTableBinder.bindPrimaryTable(sql, datasetService.resolveWarehouseTable(ds));
            String alias = root.path("metricAlias").asText("ask_metric");
            String label = root.path("metricLabel").asText("问数指标");
            AskExploreTraceLog.llmParsed(datasetId, alias, label, sql);
            AnalyticsQuery query = previous != null ? previous.copy() : new AnalyticsQuery();
            query.setQuestion(question);
            query.setExploreQuery(true);
            query.setDatasetId(datasetId);
            query.setChartType(root.path("chartType").asText("table"));
            query.setLimit(200);
            query.setExploreSqlOverride(sql);
            AdHocMeasure m = new AdHocMeasure();
            m.setAlias(alias);
            m.setLabel(label);
            m.setSqlExpr(label);
            query.setAdHocMeasures(List.of(m));
            query.setMetricCode(alias);
            query.setMetricName(label);
            return Optional.of(new ExplorePlan(query, new ExplorePlan.CatalogSeed(
                    datasetId, question, List.of(), List.of(), List.of())));
        } catch (Exception e) {
            AskExploreTraceLog.llmFailed("validate", e.getMessage());
            log.warn("llm explore json rejected: {}", e.getMessage());
            return Optional.empty();
        }
    }

}