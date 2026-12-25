package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.AskEvidencePack;
import com.wisedata.core.analytics.dto.AskIntent;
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
public class AskPlanService {

    private final AnalyticsProperties analyticsProperties;
    private final AiModelRegistry aiModelRegistry;
    private final WarehouseDatasetService warehouseDatasetService;
    private final AskPlanJsonParser askPlanJsonParser;

    public Optional<AnalyticsQuery> plan(AskIntent intent, AskEvidencePack pack, AnalyticsQuery previous,
                                         String validationFeedback) {
        if (!analyticsProperties.isAskPlanLlm()) {
            AskExploreTraceLog.pipeline("plan", "skipped askPlanLlm=false");
            return Optional.empty();
        }
        if (!analyticsProperties.isExploreWithoutPublishedMetric() && pack.getMetricHints().isEmpty()) {
            AskExploreTraceLog.pipeline("plan", "skipped exploreWithoutPublishedMetric=false");
            return Optional.empty();
        }
        String question = intent.getNormalizedQuestion() != null
                ? intent.getNormalizedQuestion()
                : pack.getOriginalQuestion();
        String dialect = warehouseDatasetService.warehouse().getDialect();
        StringBuilder user = new StringBuilder();
        user.append("数仓方言：").append(dialect == null ? "MYSQL" : dialect).append("\n\n");
        if (StringUtils.hasText(pack.getEvidenceSnippets())) {
            user.append("业务证据：\n").append(pack.getEvidenceSnippets()).append("\n\n");
        }
        if (pack.getMetricHints() != null && !pack.getMetricHints().isEmpty()) {
            user.append("已发布指标候选（可选用 metricCode）：\n");
            pack.getMetricHints().forEach(h -> user.append("- ").append(h.name()).append(" (").append(h.code()).append(")\n"));
            user.append("\n");
        }
        user.append("数仓 catalog：\n").append(pack.getCatalogText()).append("\n\n");
        user.append("用户问题：\n").append(question);
        if (StringUtils.hasText(validationFeedback)) {
            user.append("\n\n上次 DSL 校验失败，请修正：\n").append(validationFeedback);
        }
        int timeoutSec = Math.max(5, analyticsProperties.getAskPlanTimeoutSeconds());
        AskExploreTraceLog.llmRequest(pack.getCatalogText() == null ? 0 : pack.getCatalogText().length(),
                question == null ? 0 : question.length());
        String raw;
        try {
            raw = CompletableFuture.supplyAsync(() -> aiModelRegistry.getChatModel()
                            .call(new Prompt(List.of(
                                    new SystemMessage(AskPlanPrompts.PLAN_SYSTEM),
                                    new UserMessage(user.toString()))))
                            .getResult().getOutput().getText())
                    .get(timeoutSec, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            AskExploreTraceLog.llmFailed("plan-timeout", "exceeded " + timeoutSec + "s");
            return Optional.empty();
        } catch (Exception e) {
            AskExploreTraceLog.llmFailed("plan-chat", e.getMessage());
            return Optional.empty();
        }
        AskExploreTraceLog.llmRawResponse(raw);
        return askPlanJsonParser.parse(raw, question, previous);
    }
}