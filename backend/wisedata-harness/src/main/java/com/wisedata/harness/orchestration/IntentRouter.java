package com.wisedata.harness.orchestration;

import com.wisedata.common.enums.AgentType;
import com.wisedata.core.warehouse.WarehouseLayerIntentHelper;
import com.wisedata.harness.facade.AgentRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class IntentRouter {

    private final AnalyticsIntentMatcher analyticsIntentMatcher;

    public RoutedIntent route(AgentRequest request, Map<String, Object> slots) {
        if (request.getHintedAgent() != null && request.getHintedAgent() != AgentType.ORCHESTRATOR) {
            return new RoutedIntent(request.getHintedAgent(), false, 1.0);
        }
        String msg = request.getUserMessage() != null ? request.getUserMessage().toLowerCase(Locale.ROOT) : "";

        if (WarehouseLayerIntentHelper.looksLikeCleaningToDwd(request.getUserMessage())) {
            return new RoutedIntent(AgentType.ETL, false, 0.88);
        }
        if (analyticsIntentMatcher.looksLikeAnalytics(request.getUserMessage())) {
            return new RoutedIntent(AgentType.ANALYTICS, false, 0.82);
        }
        if (analyticsIntentMatcher.looksLikeEtlSubmit(request.getUserMessage())) {
            return new RoutedIntent(AgentType.ETL, false, 0.9);
        }
        if (analyticsIntentMatcher.looksLikeEtlOps(msg)) {
            return new RoutedIntent(AgentType.ETL, false, 0.85);
        }
        if (msg.contains("volume") || msg.contains("目录") || msg.contains("登记") || msg.contains("摄取")) {
            if (msg.contains("ingest") || msg.contains("解析") || msg.contains("上传")) {
                return new RoutedIntent(AgentType.MULTIMODAL, msg.contains("然后") || msg.contains("再"), 0.8);
            }
            return new RoutedIntent(AgentType.CATALOG, false, 0.8);
        }
        if (msg.contains("指标") || msg.contains("维度") || msg.contains("本体") || msg.contains("语义")) {
            if (msg.contains("审批") || msg.contains("治理") || msg.contains("校验")) {
                return new RoutedIntent(AgentType.GOVERNANCE, false, 0.85);
            }
            return new RoutedIntent(AgentType.SEMANTIC, false, 0.85);
        }
        if (msg.contains("治理") || (msg.contains("审批") && !analyticsIntentMatcher.looksLikeEtlSubmit(msg))
                || (msg.contains("口径") && !msg.contains("提交"))) {
            return new RoutedIntent(AgentType.GOVERNANCE, false, 0.85);
        }
        if (analyticsIntentMatcher.looksLikeSmallTalk(request.getUserMessage())) {
            return new RoutedIntent(AgentType.ORCHESTRATOR, false, 0.9);
        }
        if (analyticsIntentMatcher.looksLikeFreshAnalyticsQuestion(request.getUserMessage())) {
            return new RoutedIntent(AgentType.ANALYTICS, false, 0.78);
        }
        if (analyticsIntentMatcher.defaultToAnalytics()) {
            return new RoutedIntent(AgentType.ANALYTICS, false, 0.55);
        }
        return new RoutedIntent(AgentType.ORCHESTRATOR, false, 0.45);
    }
}