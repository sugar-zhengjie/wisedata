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
public class AskPlanService {

    private final AnalyticsProperties analyticsProperties;
    private final AiModelRegistry aiModelRegistry;
    private final WarehouseDatasetService warehouseDatasetService;
    private final AskPlanJsonParser askPlanJsonParser;
    private final AskLlmCallSupport askLlmCallSupport;

    public AskPlanAttempt plan(AskIntent intent, AskEvidencePack pack, AnalyticsQuery previous,
                               String validationFeedback) {
        if (!analyticsProperties.isAskPlanLlm()) {
            AskExploreTraceLog.pipeline("plan", "skipped askPlanLlm=false");
            return AskPlanAttempt.fail(AskPlanAttempt.Status.SKIPPED_DISABLED, "askPlanLlm=false");
        }
        if (!analyticsProperties.isExploreWithoutPublishedMetric() && pack.getMetricHints().isEmpty()) {
            AskExploreTraceLog.pipeline("plan", "skipped exploreWithoutPublishedMetric=false");
            return AskPlanAttempt.fail(AskPlanAttempt.Status.SKIPPED_POLICY, "exploreWithoutPublishedMetric=false");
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
            user.append("\n\n修正指引（错误与反思）：\n").append(validationFeedback);
        }
        int timeoutSec = Math.max(5, analyticsProperties.getAskPlanTimeoutSeconds());
        AskExploreTraceLog.llmRequest(pack.getCatalogText() == null ? 0 : pack.getCatalogText().length(),
                question == null ? 0 : question.length());
        String raw;
        try {
            raw = askLlmCallSupport.call(() -> aiModelRegistry.getChatModel()
                            .call(new Prompt(List.of(
                                    new SystemMessage(AskPlanPrompts.PLAN_SYSTEM),
                                    new UserMessage(user.toString()))))
                            .getResult().getOutput().getText(),
                    timeoutSec);
        } catch (TimeoutException e) {
            AskExploreTraceLog.llmFailed("plan-timeout", "exceeded " + timeoutSec + "s");
            return AskPlanAttempt.fail(AskPlanAttempt.Status.TIMEOUT, "exceeded " + timeoutSec + "s");
        } catch (Exception e) {
            AskExploreTraceLog.llmFailed("plan-chat", e.getMessage());
            return AskPlanAttempt.fail(AskPlanAttempt.Status.LLM_ERROR, e.getMessage());
        }
        AskExploreTraceLog.llmRawResponse(raw);
        Optional<AnalyticsQuery> parsed = askPlanJsonParser.parse(raw, question, previous);
        if (parsed.isEmpty()) {
            return AskPlanAttempt.fail(AskPlanAttempt.Status.JSON_EMPTY, trimRaw(raw));
        }
        return AskPlanAttempt.ok(parsed.get());
    }

    private static String trimRaw(String raw) {
        if (raw == null) {
            return null;
        }
        String t = raw.trim();
        return t.length() > 120 ? t.substring(0, 119) + "…" : t;
    }
}