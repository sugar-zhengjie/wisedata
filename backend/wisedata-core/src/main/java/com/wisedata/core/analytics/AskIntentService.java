package com.wisedata.core.analytics;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.core.analytics.dto.AskCompileContext;
import com.wisedata.core.analytics.dto.AskIntent;
import com.wisedata.core.analytics.dto.AskIntentKind;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.model.AiModelRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Slf4j
@Service
@RequiredArgsConstructor
public class AskIntentService {

    private static final String SYSTEM = """
            你是问数意图分类器。根据用户消息输出 JSON（不要 markdown）：
            {"kind":"ANALYTICS_QUERY|CLARIFY_FOLLOWUP|WAREHOUSE_BUILD|NON_ANALYTICS",
             "normalizedQuestion":"<复述后的问数问题>",
             "requiresWarehouseHint":<true|false>,
             "confidence":<0-1>}
            ANALYTICS_QUERY：统计、占比、汇总、按维度分析等。
            WAREHOUSE_BUILD：明确要求建仓、入仓、清洗到 DWD/DWS。
            """;

    private final AnalyticsProperties analyticsProperties;
    private final AiModelRegistry aiModelRegistry;
    private final ObjectMapper objectMapper;
    private final AskLlmCallSupport askLlmCallSupport;

    public AskIntent recognize(AskCompileContext ctx) {
        String question = ctx.getQuestion();
        if (!StringUtils.hasText(question)) {
            return AskIntent.builder()
                    .kind(AskIntentKind.NON_ANALYTICS)
                    .normalizedQuestion("")
                    .confidence(0)
                    .build();
        }
        if (!analyticsProperties.isAskIntentLlm()) {
            return heuristic(question);
        }
        Map<String, Object> slots = ctx.sessionSlots();
        String user = "用户消息：" + question.trim()
                + (slots.isEmpty() ? "" : "\n会话上下文摘要：" + slots.keySet());
        int timeoutSec = Math.max(5, analyticsProperties.getAskIntentTimeoutSeconds());
        try {
            String raw = askLlmCallSupport.call(() -> aiModelRegistry.getChatModel()
                            .call(new Prompt(List.of(new SystemMessage(SYSTEM), new UserMessage(user))))
                            .getResult().getOutput().getText(),
                    timeoutSec);
            AskIntent parsed = parseJson(raw, question);
            AskExploreTraceLog.pipeline("intent", parsed.getKind().name() + " conf=" + parsed.getConfidence());
            return parsed;
        } catch (TimeoutException e) {
            log.warn("ask intent llm timeout");
        } catch (Exception e) {
            log.warn("ask intent llm failed: {}", e.getMessage());
        }
        return heuristic(question);
    }

    private AskIntent heuristic(String question) {
        String q = question.trim();
        if (q.contains("建仓") || q.contains("入仓") || q.contains("清洗到")) {
            return AskIntent.builder()
                    .kind(AskIntentKind.WAREHOUSE_BUILD)
                    .normalizedQuestion(q)
                    .requiresWarehouseHint(true)
                    .confidence(0.65)
                    .build();
        }
        return AskIntent.analyticsDefault(q);
    }

    private AskIntent parseJson(String raw, String fallbackQuestion) {
        if (!StringUtils.hasText(raw)) {
            return AskIntent.analyticsDefault(fallbackQuestion);
        }
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return AskIntent.analyticsDefault(fallbackQuestion);
        }
        try {
            JsonNode root = objectMapper.readTree(raw.substring(start, end + 1));
            AskIntentKind kind = AskIntentKind.ANALYTICS_QUERY;
            if (root.hasNonNull("kind")) {
                kind = AskIntentKind.valueOf(root.get("kind").asText(AskIntentKind.ANALYTICS_QUERY.name()));
            }
            String normalized = root.path("normalizedQuestion").asText(fallbackQuestion);
            boolean wh = root.path("requiresWarehouseHint").asBoolean(false);
            double conf = root.path("confidence").asDouble(0.7);
            return AskIntent.builder()
                    .kind(kind)
                    .normalizedQuestion(normalized)
                    .requiresWarehouseHint(wh)
                    .confidence(conf)
                    .build();
        } catch (Exception e) {
            return AskIntent.analyticsDefault(fallbackQuestion);
        }
    }
}