package com.wisedata.server.warehouse;

import com.wisedata.common.enums.AgentType;
import com.wisedata.core.config.AskReadyProperties;
import com.wisedata.core.warehouse.AnalyticsReadinessService;
import com.wisedata.core.warehouse.dto.AnalyticsReadinessDecision;
import com.wisedata.harness.conversation.ConversationContextService;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.orchestration.AnalyticsDispatchPlanner;
import com.wisedata.harness.orchestration.RoutedIntent;
import com.wisedata.harness.session.HarnessSessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class AnalyticsDispatchPlannerImpl implements AnalyticsDispatchPlanner {

    private final AnalyticsReadinessService analyticsReadinessService;
    private final WarehousePlanOrchestrator warehousePlanOrchestrator;
    private final ConversationContextService conversationContextService;
    private final HarnessSessionService harnessSessionService;
    private final AskReadyProperties askReadyProperties;

    @Override
    public boolean appliesTo(RoutedIntent routed) {
        if (!askReadyProperties.isPlannerEnabledForAnalytics()) {
            return false;
        }
        return routed != null
                && !routed.isMixed()
                && routed.getAgentType() == AgentType.ANALYTICS;
    }

    @Override
    public Optional<AgentResponse> beforeAnalytics(AgentRequest request, RoutedIntent routed) {
        Map<String, Object> slots = harnessSessionService.getSlots(request.getSessionId());
        Object skipFlag = slots.get("plannerSkipReadinessOnce");
        if (Boolean.TRUE.equals(skipFlag) || "true".equalsIgnoreCase(String.valueOf(skipFlag))) {
            harnessSessionService.mergeSlots(request.getSessionId(), Map.of("plannerSkipReadinessOnce", false));
            return Optional.empty();
        }
        String ragQuery = conversationContextService.resolveRagQuery(request.getSessionId(), request.getUserMessage());
        AnalyticsReadinessDecision decision = analyticsReadinessService.evaluate(request.getUserMessage(), ragQuery);
        if (decision.getOutcome() == AnalyticsReadinessDecision.Outcome.PROCEED) {
            if (decision.getPreferredDatasetId() != null) {
                harnessSessionService.mergeSlots(request.getSessionId(),
                        Map.of("activeDatasetId", decision.getPreferredDatasetId(),
                                "plannerLastAction", "REUSE"));
            }
            return Optional.empty();
        }
        AgentResponse response = warehousePlanOrchestrator.respondForAnalyticsPlanner(
                decision, request.getUserMessage(), request.getSessionId());
        return Optional.of(response);
    }
}