package com.wisedata.server.warehouse;

import com.wisedata.common.enums.AgentType;
import com.wisedata.common.workflow.WorkflowTraceContext;
import com.wisedata.core.config.AskReadyProperties;
import com.wisedata.core.warehouse.AnalyticsReadinessService;
import com.wisedata.core.warehouse.dto.AnalyticsReadinessDecision;
import com.wisedata.harness.conversation.ConversationContextService;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.orchestration.AnalyticsDispatchPlanner;
import com.wisedata.harness.orchestration.RoutedIntent;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.workflow.WorkflowTimelineService;
import com.wisedata.harness.workflow.WorkflowTraceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashMap;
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
    private final WorkflowTimelineService workflowTimelineService;
    private final WorkflowTraceService workflowTraceService;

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
        String sessionId = request.getSessionId();
        Map<String, Object> slots = harnessSessionService.getSlots(sessionId);
        Object skipFlag = slots.get("plannerSkipReadinessOnce");
        if (Boolean.TRUE.equals(skipFlag) || "true".equalsIgnoreCase(String.valueOf(skipFlag))) {
            harnessSessionService.mergeSlots(sessionId, Map.of("plannerSkipReadinessOnce", false));
            workflowTimelineService.updateStep(sessionId, "etl_run", "success", "ETL 已完成", Map.of());
            workflowTimelineService.updateStep(sessionId, "analytics_chart", "running", "续跑问数…", Map.of());
            return Optional.empty();
        }
        workflowTimelineService.beginRun(sessionId, request.getUserMessage());
        String readinessSpan = workflowTraceService.openSpan(sessionId, "planner_readiness", "数据就绪评估",
                WorkflowTraceContext.currentParentId(), Map.of("agent", "PLANNER"));
        workflowTimelineService.updateStep(sessionId, "readiness", "running", "评估数据分层与可答性…", Map.of());
        String ragQuery = conversationContextService.resolveRagQuery(sessionId, request.getUserMessage());
        AnalyticsReadinessDecision decision = analyticsReadinessService.evaluate(request.getUserMessage(), ragQuery);
        if (decision.getOutcome() == AnalyticsReadinessDecision.Outcome.PROCEED) {
            if (decision.getPreferredDatasetId() != null) {
                harnessSessionService.mergeSlots(sessionId,
                        Map.of("activeDatasetId", decision.getPreferredDatasetId(),
                                "plannerLastAction", "REUSE"));
                workflowTimelineService.updateStep(sessionId, "readiness", "success",
                        "复用数据集 #" + decision.getPreferredDatasetId(), Map.of("datasetId", decision.getPreferredDatasetId()));
            } else {
                workflowTimelineService.updateStep(sessionId, "readiness", "success", "数据已就绪", Map.of());
            }
            Map<String, Object> meta = planMeta(decision);
            workflowTraceService.closeSpan(sessionId, readinessSpan, "success", "PROCEED · " + planAction(decision), meta);
            markSkippedWarehouseSteps(sessionId);
            workflowTimelineService.updateStep(sessionId, "analytics_chart", "running", "生成查询与图表…", Map.of());
            return Optional.empty();
        }
        workflowTimelineService.updateStep(sessionId, "readiness", "success", "需建仓或澄清后再问数", Map.of());
        workflowTraceService.closeSpan(sessionId, readinessSpan, "success", decision.getOutcome().name(), planMeta(decision));
        AgentResponse response = warehousePlanOrchestrator.respondForAnalyticsPlanner(
                decision, request.getUserMessage(), sessionId);
        return Optional.of(response);
    }

    private void markSkippedWarehouseSteps(String sessionId) {
        workflowTimelineService.updateStep(sessionId, "plan", "skipped", "无需新建 ETL", Map.of());
        workflowTimelineService.updateStep(sessionId, "etl_draft", "skipped", null, Map.of());
        workflowTimelineService.updateStep(sessionId, "approval", "skipped", null, Map.of());
        workflowTimelineService.updateStep(sessionId, "etl_run", "skipped", null, Map.of());
    }

    private static String planAction(AnalyticsReadinessDecision decision) {
        return decision.getPlan() != null && decision.getPlan().getAction() != null
                ? decision.getPlan().getAction() : "";
    }

    private static Map<String, Object> planMeta(AnalyticsReadinessDecision decision) {
        Map<String, Object> meta = new HashMap<>();
        if (decision.getPlan() != null) {
            var p = decision.getPlan();
            meta.put("action", p.getAction());
            meta.put("confidence", p.getConfidence());
            meta.put("startLayer", p.getStartLayer());
            meta.put("buildLayers", p.getBuildLayers());
            meta.put("missingLayers", p.getMissingLayers());
        }
        meta.put("outcome", decision.getOutcome().name());
        return meta;
    }
}