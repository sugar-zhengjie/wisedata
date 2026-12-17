package com.wisedata.server.warehouse;

import com.wisedata.common.enums.AgentType;
import com.wisedata.core.analytics.AnalyticsQueryService;
import com.wisedata.core.analytics.BiReportIntent;
import com.wisedata.core.config.AskReadyProperties;
import com.wisedata.core.warehouse.dto.AnalyticsReadinessDecision;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.etl.flow.FlowDraftGenerator;
import com.wisedata.etl.flow.FlowService;
import com.wisedata.etl.flow.dto.FlowSaveRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.skill.ClarifySkill;
import com.wisedata.harness.workflow.WorkflowTimelineService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class WarehousePlanOrchestrator {

    private final ClarifySkill clarifySkill;
    private final FlowDraftGenerator flowDraftGenerator;
    private final FlowService flowService;
    private final AnalyticsQueryService analyticsQueryService;
    private final AskReadyProperties askReadyProperties;
    private final HarnessSessionService harnessSessionService;
    private final WorkflowTimelineService workflowTimelineService;

    public AgentResponse respondForExplicitWarehouseAsk(WarehouseBuildPlan plan, String userMessage, String sessionId) {
        return buildFromPlan(plan, userMessage, sessionId, false);
    }

    public AgentResponse respondForAnalyticsPlanner(AnalyticsReadinessDecision decision, String userMessage, String sessionId) {
        return switch (decision.getOutcome()) {
            case CLARIFY -> clarifyResponse(decision.getPlan(), userMessage, sessionId, true);
            case NEED_BUILD -> buildFromPlan(decision.getPlan(), userMessage, sessionId, true);
            case PROCEED -> throw new IllegalStateException("PROCEED should not call respondForAnalyticsPlanner");
        };
    }

    private AgentResponse clarifyResponse(WarehouseBuildPlan plan, String userMessage, String sessionId,
                                          boolean fromAnalyticsPlanner) {
        String hint = plan.getClarifyHint() != null ? plan.getClarifyHint() : clarifySkill.buildClarifyHint(userMessage);
        if (fromAnalyticsPlanner) {
            workflowTimelineService.storePlanDraft(sessionId, plan);
            workflowTimelineService.updateStep(sessionId, "plan", "success", planSummary(plan), Map.of());
            workflowTimelineService.updateStep(sessionId, "clarify", "waiting_user", hint, Map.of());
        }
        List<ConversationEvent> events = new ArrayList<>();
        events.add(planEvent(plan));
        if (fromAnalyticsPlanner) {
            events.add(dataNotReadyEvent(plan, List.of("clarify")));
        }
        events.add(ConversationEvent.builder()
                .type("clarification_required")
                .payload(Map.of("hint", hint, "plan", planPayload(plan)))
                .build());
        return AgentResponse.builder()
                .replyText(hint)
                .agentUsed(AgentType.ANALYTICS)
                .events(events)
                .build();
    }

    private AgentResponse buildFromPlan(WarehouseBuildPlan plan, String userMessage, String sessionId, boolean fromAnalyticsPlanner) {
        List<ConversationEvent> events = new ArrayList<>();
        events.add(planEvent(plan));
        if (fromAnalyticsPlanner) {
            events.add(dataNotReadyEvent(plan, List.of("etl_draft", "approval", "re_ask")));
        }
        if (plan.isNeedClarify()) {
            return clarifyResponse(plan, userMessage, sessionId, fromAnalyticsPlanner);
        }
        if (fromAnalyticsPlanner) {
            workflowTimelineService.storePlanDraft(sessionId, plan);
            workflowTimelineService.updateStep(sessionId, "plan", "success", planSummary(plan), Map.of());
        }
        if ("REUSE".equals(plan.getAction()) && plan.getStartDatasetId() != null) {
            analyticsQueryService.previewDataset(plan.getStartDatasetId(), 50);
            if (fromAnalyticsPlanner) {
                workflowTimelineService.updateStep(sessionId, "etl_draft", "skipped", "复用已有数据", Map.of());
                workflowTimelineService.updateStep(sessionId, "approval", "skipped", null, Map.of());
                workflowTimelineService.updateStep(sessionId, "etl_run", "skipped", null, Map.of());
                workflowTimelineService.updateStep(sessionId, "analytics_chart", "running", "基于复用数据集…", Map.of());
            }
            String reuseHint = plan.getReuseDatasetByLayer() != null && !plan.getReuseDatasetByLayer().isEmpty()
                    ? "（已覆盖分层：" + plan.getReuseDatasetByLayer() + "）"
                    : "";
            return AgentResponse.builder()
                    .replyText("无需新建 ETL：复用已有 " + plan.getStartLayer() + " 数据集 #"
                            + plan.getStartDatasetId() + reuseHint + "，已预览最多 50 行。")
                    .agentUsed(AgentType.ANALYTICS)
                    .events(events)
                    .uiHints(Map.of("datasetId", plan.getStartDatasetId()))
                    .build();
        }
        if ("PARTIAL".equals(plan.getAction()) || "FULL".equals(plan.getAction())) {
            if (plan.getConfidence() < askReadyProperties.getMinConfidenceForExec()) {
                String hint = plan.getClarifyHint() != null ? plan.getClarifyHint()
                        : "置信度不足（" + plan.getConfidence() + "），请补充口径、时间范围与维度后再建仓。";
                events.add(ConversationEvent.builder()
                        .type("data_quality_low_confidence")
                        .payload(Map.of("confidence", plan.getConfidence(), "hint", hint, "evidence", plan.getEvidence()))
                        .build());
                if (fromAnalyticsPlanner) {
                    workflowTimelineService.updateStep(sessionId, "clarify", "waiting_user", hint, Map.of());
                }
                return AgentResponse.builder()
                        .replyText(hint)
                        .agentUsed(AgentType.ANALYTICS)
                        .events(events)
                        .build();
            }
            FlowSaveRequest draft = flowDraftGenerator.fromPlan("问数建仓-" + sessionId, plan, userMessage);
            if (fromAnalyticsPlanner) {
                draft.setSourceSessionKey(sessionId);
            }
            var flow = flowService.saveFlow(draft);
            if (fromAnalyticsPlanner) {
                harnessSessionService.mergeSlots(sessionId, Map.of(
                        "plannerPendingQuestion", userMessage,
                        "plannerFlowId", flow.getId(),
                        "plannerAwaitingEtl", true,
                        "activeFlowId", flow.getId()));
                workflowTimelineService.updateStep(sessionId, "etl_draft", "success",
                        "ETL 草案 #" + flow.getId(), Map.of("flowId", flow.getId()));
                workflowTimelineService.updateStep(sessionId, "approval", "waiting_user",
                        "审改画布后提交审批并 FULL 运行", Map.of("flowId", flow.getId()));
                workflowTimelineService.updateStep(sessionId, "etl_run", "pending", "等待 FULL 运行", Map.of("flowId", flow.getId()));
            }
            events.add(ConversationEvent.builder()
                    .type("flow_draft_ready")
                    .payload(Map.of("flowId", flow.getId(), "status", flow.getStatus(),
                            "awaitingResume", fromAnalyticsPlanner && askReadyProperties.isAutoResumeAfterEtl()))
                    .build());
            String layerNote = buildLayerNote(plan);
            String reply = fromAnalyticsPlanner
                    ? "目标分层 " + layerNote + "（" + plan.getAction() + "）。已生成 ETL 草案 #"
                    + flow.getId() + "，请审改并提交审批；FULL 运行成功后将在此会话自动续跑原问题。"
                    : "已生成 ETL 草案 #" + flow.getId() + "（" + layerNote + "），请在流程页审改并提交审批后 FULL 运行。";
            return AgentResponse.builder()
                    .replyText(reply)
                    .agentUsed(AgentType.ETL)
                    .events(events)
                    .uiHints(Map.of("link", "/etl/flows/" + flow.getId()))
                    .build();
        }
        return AgentResponse.builder()
                .replyText(clarifySkill.buildClarifyHint(userMessage))
                .agentUsed(AgentType.ORCHESTRATOR)
                .events(events)
                .build();
    }

    private ConversationEvent planEvent(WarehouseBuildPlan plan) {
        return ConversationEvent.builder()
                .type("warehouse_plan")
                .payload(planPayload(plan))
                .build();
    }

    private ConversationEvent dataNotReadyEvent(WarehouseBuildPlan plan, List<String> nextSteps) {
        return ConversationEvent.builder()
                .type("data_not_ready_plan")
                .payload(Map.of(
                        "plan", planPayload(plan),
                        "nextSteps", nextSteps,
                        "message", "数据未就绪，需先清洗/分层入仓后再问数"))
                .build();
    }

    private static String planSummary(WarehouseBuildPlan plan) {
        String bi = plan.isBiChartSpecified()
                ? new BiReportIntent(plan.getBiChartType(), plan.getBiChartDimension(), plan.getBiChartMeasure(), true).describe()
                : "报表按结果自动匹配";
        return plan.getAction() + " · " + bi;
    }

    private static String buildLayerNote(WarehouseBuildPlan plan) {
        StringBuilder sb = new StringBuilder();
        if (plan.getTargetLayers() != null) {
            sb.append("链路").append(plan.getTargetLayers());
        }
        if (plan.getReuseDatasetByLayer() != null && !plan.getReuseDatasetByLayer().isEmpty()) {
            sb.append("，复用").append(plan.getReuseDatasetByLayer());
        }
        if (plan.getBuildLayers() != null && !plan.getBuildLayers().isEmpty()) {
            sb.append("，需建仓").append(plan.getBuildLayers());
        }
        return !sb.isEmpty() ? sb.toString() : String.valueOf(plan.getMissingLayers());
    }

    private Map<String, Object> planPayload(WarehouseBuildPlan plan) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("action", plan.getAction());
        m.put("startDatasetId", plan.getStartDatasetId());
        m.put("startLayer", plan.getStartLayer());
        m.put("targetLayers", plan.getTargetLayers());
        m.put("buildLayers", plan.getBuildLayers());
        m.put("reuseDatasetByLayer", plan.getReuseDatasetByLayer());
        m.put("confidence", plan.getConfidence());
        m.put("missingLayers", plan.getMissingLayers());
        m.put("skipLayers", plan.getSkipLayers());
        m.put("evidence", plan.getEvidence());
        return m;
    }
}