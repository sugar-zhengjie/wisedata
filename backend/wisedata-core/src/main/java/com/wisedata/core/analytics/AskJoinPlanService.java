package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.AskEvidencePack;
import com.wisedata.core.analytics.dto.AskIntent;
import com.wisedata.core.analytics.dto.AskPlanAttempt;
import com.wisedata.core.config.AnalyticsProperties;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Slf4j
@Service
@RequiredArgsConstructor
public class AskJoinPlanService {

    private final AnalyticsProperties analyticsProperties;
    private final AiModelRegistry aiModelRegistry;
    private final WarehouseDatasetService warehouseDatasetService;
    private final AskPlanJsonParser askPlanJsonParser;
    private final AskLlmCallSupport askLlmCallSupport;

    public AskPlanAttempt planJoin(AskIntent intent, AskEvidencePack pack, AnalyticsQuery previous,
                                   String validationFeedback) {
        if (!analyticsProperties.isAskJoinPlanEnabled()) {
            return AskPlanAttempt.fail(AskPlanAttempt.Status.SKIPPED_POLICY, "askJoinPlanEnabled=false");
        }
        if (!analyticsProperties.isAskPlanLlm()) {
            return AskPlanAttempt.fail(AskPlanAttempt.Status.SKIPPED_DISABLED, "askPlanLlm=false");
        }
        if (pack == null || pack.getTables() == null || pack.getTables().size() < 2) {
            return AskPlanAttempt.fail(AskPlanAttempt.Status.SKIPPED_POLICY, "recallTables<2");
        }
        String question = intent.getNormalizedQuestion() != null
                ? intent.getNormalizedQuestion()
                : pack.getOriginalQuestion();
        String dialect = warehouseDatasetService.warehouse().getDialect();
        StringBuilder user = new StringBuilder();
        user.append("数仓方言：").append(dialect == null ? "MYSQL" : dialect).append("\n\n");
        user.append("本步骤：多表 JOIN 规划。召回表已按 score 排序。\n\n");
        if (StringUtils.hasText(pack.getCatalogText())) {
            user.append(pack.getCatalogText()).append("\n\n");
        }
        user.append("用户问题：\n").append(question);
        if (StringUtils.hasText(validationFeedback)) {
            user.append("\n\n单表 Plan 失败原因：\n").append(validationFeedback);
        }
        int timeoutSec = Math.max(5, analyticsProperties.getAskPlanTimeoutSeconds());
        AskExploreTraceLog.pipeline("join-plan", "start tables=" + pack.getTables().size());
        String raw;
        try {
            raw = askLlmCallSupport.call(() -> aiModelRegistry.getChatModel()
                            .call(new Prompt(List.of(
                                    new SystemMessage(AskJoinPlanPrompts.JOIN_SYSTEM),
                                    new UserMessage(user.toString()))))
                            .getResult().getOutput().getText(),
                    timeoutSec);
        } catch (TimeoutException e) {
            AskExploreTraceLog.pipeline("join-plan", "timeout");
            return AskPlanAttempt.fail(AskPlanAttempt.Status.TIMEOUT, "join-plan exceeded " + timeoutSec + "s");
        } catch (Exception e) {
            AskExploreTraceLog.pipeline("join-plan", "error " + e.getMessage());
            return AskPlanAttempt.fail(AskPlanAttempt.Status.LLM_ERROR, e.getMessage());
        }
        Optional<AnalyticsQuery> parsed = askPlanJsonParser.parse(raw, question, previous);
        if (parsed.isEmpty()) {
            return AskPlanAttempt.fail(AskPlanAttempt.Status.JSON_EMPTY, "join-plan parse empty");
        }
        AnalyticsQuery q = parsed.get();
        if (!StringUtils.hasText(q.getExploreSqlOverride())) {
            return AskPlanAttempt.fail(AskPlanAttempt.Status.JSON_EMPTY, "join-plan missing exploreSqlOverride");
        }
        q.setExploreQuery(true);
        AskExploreTraceLog.pipeline("join-plan", "ok datasetId=" + q.getDatasetId());
        return AskPlanAttempt.ok(q);
    }
}