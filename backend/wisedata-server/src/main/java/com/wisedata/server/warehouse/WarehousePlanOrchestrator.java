package com.wisedata.server.warehouse;

import com.wisedata.common.enums.AgentType;
import com.wisedata.core.analytics.AnalyticsQueryService;
import com.wisedata.core.analytics.BiReportIntent;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.config.AskReadyProperties;
import com.wisedata.core.project.PlatformProjectService;
import com.wisedata.core.warehouse.WarehouseBuildPlanMaps;
import com.wisedata.core.warehouse.dto.AnalyticsReadinessDecision;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.etl.flow.EtlFlowGraphMaterializer;
import com.wisedata.etl.flow.FlowService;
import com.wisedata.core.entity.EtlFlow;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.session.FlowAnalyticsQuerySlots;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.session.SessionFlowSlots;
import com.wisedata.harness.skill.ClarifySkill;
import com.wisedata.common.agent.AgentCommand;
import com.wisedata.harness.orchestration.WarehouseEtlCommandFactory;
import com.wisedata.harness.workflow.WorkflowRunCoordinator;
import com.wisedata.harness.workflow.WorkflowTimelineService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class WarehousePlanOrchestrator {

    private final ClarifySkill clarifySkill;
    private final EtlFlowGraphMaterializer etlFlowGraphMaterializer;
    private final FlowService flowService;
    private final AnalyticsQueryService analyticsQueryService;
    private final AskReadyProperties askReadyProperties;
    private final HarnessSessionService harnessSessionService;
    private final WorkflowTimelineService workflowTimelineService;
    private final PlatformProjectService platformProjectService;

    public AgentResponse respondForExplicitWarehouseAsk(WarehouseBuildPlan plan, String userMessage, String sessionId) {
        // Harness 问数会话内建仓与问数规划器共用同一 Workflow 时间线
        return buildFromPlan(plan, userMessage, sessionId, shouldSyncWorkflow(sessionId, false));
    }

    public AgentResponse respondForAnalyticsPlanner(AnalyticsReadinessDecision decision, String userMessage, String sessionId) {
        return switch (decision.getOutcome()) {
            case CLARIFY -> clarifyResponse(decision.getPlan(), userMessage, sessionId, true);
            case NEED_BUILD -> proposeBuildFromPlan(decision.getPlan(), userMessage, sessionId, true);
            case PROCEED -> throw new IllegalStateException("PROCEED should not call respondForAnalyticsPlanner");
        };
    }

    /** 用户已回复「确认建仓」后，根据已存规划生成 ETL 草案。 */
    public AgentResponse executeConfirmedBuild(WarehouseBuildPlan plan, String userMessage, String sessionId) {
        return materializeEtlDraft(plan, userMessage, sessionId, true);
    }

    /**
     * 问数已出结果后的后台入仓：生成 DAG、提交审批（项目开启 {@code etl_auto_approve} 时自动通过并 FULL）。
     */
    public void materializeSubmitAndRunPipeline(WarehouseBuildPlan plan, String userMessage, String sessionId,
                                                boolean forceAfterExplore) {
        if (!askReadyProperties.isServerWarehousePipeline()) {
            return;
        }
        if (plan == null || !StringUtils.hasText(sessionId)) {
            return;
        }
        if (!forceAfterExplore && plan.getConfidence() < askReadyProperties.getMinConfidenceForExec()) {
            return;
        }
        if (plan.isNeedClarify() && !forceAfterExplore) {
            return;
        }
        EtlFlow flow = etlFlowGraphMaterializer.saveWarehouseDraft(
                plan, userMessage, "问数建仓-" + sessionId, sessionId, null, plan.getStartDatasetId());
        SessionFlowSlots.track(harnessSessionService, sessionId, flow.getId());
        FlowAnalyticsQuerySlots.bindQuestion(harnessSessionService, sessionId, flow.getId(), userMessage);
        harnessSessionService.mergeSlots(sessionId, Map.of(
                "plannerPendingQuestion", userMessage,
                "plannerFlowId", flow.getId(),
                "plannerAwaitingEtl", true,
                "activeFlowId", flow.getId(),
                WorkflowRunCoordinator.SLOT_AWAITING_BUILD_CONFIRM, false,
                WorkflowRunCoordinator.SLOT_AWAITING_CLARIFY, false));
        workflowTimelineService.updateStep(sessionId, "clarify", "skipped", "指标已识别", Map.of());
        workflowTimelineService.updateStep(sessionId, "etl_draft", "success",
                "ETL 草案 #" + flow.getId(), Map.of("flowId", flow.getId()));
        workflowTimelineService.updateStep(sessionId, "approval", "running",
                "提交审批…", Map.of("flowId", flow.getId()));
        flowService.submitForApproval(flow.getId(), "buddy-ask-pipeline");
        Long projectId = flow.getProjectId() != null
                ? flow.getProjectId() : ProjectContextHolder.requireProjectId();
        if (platformProjectService.isEtlAutoApprove(projectId)) {
            workflowTimelineService.updateStep(sessionId, "approval", "success",
                    "项目已关闭审批，已自动通过", Map.of("flowId", flow.getId()));
            workflowTimelineService.updateStep(sessionId, "etl_run", "running",
                    "正在自动全量运行", Map.of("flowId", flow.getId()));
        } else {
            workflowTimelineService.updateStep(sessionId, "approval", "waiting_user",
                    "请审批后 FULL 运行", Map.of("flowId", flow.getId()));
            workflowTimelineService.updateStep(sessionId, "etl_run", "pending",
                    "等待 FULL 运行", Map.of("flowId", flow.getId()));
        }
    }

    private AgentResponse clarifyResponse(WarehouseBuildPlan plan, String userMessage, String sessionId,
                                          boolean fromAnalyticsPlanner) {
        String hint = plan.getClarifyHint() != null ? plan.getClarifyHint() : clarifySkill.buildClarifyHint(userMessage);
        if (shouldSyncWorkflow(sessionId, fromAnalyticsPlanner)) {
            workflowTimelineService.storePlanDraft(sessionId, plan);
            workflowTimelineService.updateStep(sessionId, "plan", "success", planSummary(plan), Map.of());
            workflowTimelineService.updateStep(sessionId, "clarify", "waiting_user", hint, Map.of());
            harnessSessionService.mergeSlots(sessionId,
                    Map.of(WorkflowRunCoordinator.SLOT_AWAITING_CLARIFY, true));
        }
        List<ConversationEvent> events = new ArrayList<>();
        events.add(planEvent(plan));
        if (shouldSyncWorkflow(sessionId, fromAnalyticsPlanner)) {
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
        if (plan.isNeedClarify()) {
            return clarifyResponse(plan, userMessage, sessionId, fromAnalyticsPlanner);
        }
        if ("REUSE".equals(plan.getAction()) && plan.getStartDatasetId() != null) {
            analyticsQueryService.previewDataset(plan.getStartDatasetId(), 50);
            if (shouldSyncWorkflow(sessionId, fromAnalyticsPlanner)) {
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
            return proposeBuildFromPlan(plan, userMessage, sessionId, fromAnalyticsPlanner);
        }
        return AgentResponse.builder()
                .replyText(clarifySkill.buildClarifyHint(userMessage))
                .agentUsed(AgentType.ORCHESTRATOR)
                .events(events)
                .build();
    }

    private AgentResponse proposeBuildFromPlan(WarehouseBuildPlan plan, String userMessage, String sessionId,
                                               boolean fromAnalyticsPlanner) {
        List<ConversationEvent> events = new ArrayList<>();
        events.add(planEvent(plan));
        if (shouldSyncWorkflow(sessionId, fromAnalyticsPlanner)) {
            events.add(dataNotReadyEvent(plan, List.of("confirm_build")));
            workflowTimelineService.updateStep(sessionId, "readiness", "success", "需建仓或澄清后再问数", Map.of());
            workflowTimelineService.storePlanDraft(sessionId, plan);
            workflowTimelineService.updateStep(sessionId, "plan", "success", planSummary(plan), Map.of());
        }
        if (plan.getConfidence() < askReadyProperties.getMinConfidenceForExec()) {
            String hint = plan.getClarifyHint() != null ? plan.getClarifyHint()
                    : "置信度不足（" + plan.getConfidence() + "），请补充口径、时间范围与维度后再建仓。";
            events.add(ConversationEvent.builder()
                    .type("data_quality_low_confidence")
                    .payload(Map.of("confidence", plan.getConfidence(), "hint", hint, "evidence", plan.getEvidence()))
                    .build());
            if (shouldSyncWorkflow(sessionId, fromAnalyticsPlanner)) {
                workflowTimelineService.updateStep(sessionId, "clarify", "waiting_user", hint, Map.of());
                harnessSessionService.mergeSlots(sessionId,
                        Map.of(WorkflowRunCoordinator.SLOT_AWAITING_CLARIFY, true));
            }
            return AgentResponse.builder()
                    .replyText(hint)
                    .agentUsed(AgentType.ANALYTICS)
                    .events(events)
                    .build();
        }
        String layerNote = buildLayerNote(plan);
        String hint = "指标已识别，但当前还缺少可问数的数仓分层（" + layerNote + "）。"
                + "若需要按规划清洗入仓，请回复「确认建仓」，我会生成 ETL 草案；审批并跑通后，再在右侧点击「确认问数」。"
                + (plan.getClarifyHint() != null ? " " + plan.getClarifyHint() : "");
        if (shouldSyncWorkflow(sessionId, fromAnalyticsPlanner)) {
            workflowTimelineService.updateStep(sessionId, "clarify", "skipped", "指标已识别", Map.of());
            workflowTimelineService.updateStep(sessionId, "etl_draft", "waiting_user",
                    "等待确认建仓", Map.of());
            workflowTimelineService.updateStep(sessionId, "approval", "pending", "确认建仓后生成 DAG", Map.of());
            workflowTimelineService.updateStep(sessionId, "etl_run", "pending", null, Map.of());
            workflowTimelineService.updateStep(sessionId, "analytics_chart", "pending", "建仓完成后再问数", Map.of());
            harnessSessionService.mergeSlots(sessionId, Map.of(
                    WorkflowRunCoordinator.SLOT_AWAITING_BUILD_CONFIRM, true,
                    WorkflowRunCoordinator.SLOT_AWAITING_CLARIFY, false,
                    "plannerPendingQuestion", userMessage));
        }
        events.add(ConversationEvent.builder()
                .type("build_confirmation_required")
                .payload(Map.of("hint", hint, "plan", planPayload(plan)))
                .build());
        return AgentResponse.builder()
                .replyText(hint)
                .agentUsed(AgentType.ANALYTICS)
                .events(events)
                .build();
    }

    private AgentResponse materializeEtlDraft(WarehouseBuildPlan plan, String userMessage, String sessionId,
                                              boolean fromAnalyticsPlanner) {
        List<ConversationEvent> events = new ArrayList<>();
        events.add(planEvent(plan));
        if (plan.getConfidence() < askReadyProperties.getMinConfidenceForExec()) {
            return proposeBuildFromPlan(plan, userMessage, sessionId, fromAnalyticsPlanner);
        }
        if (!askReadyProperties.isServerWarehousePipeline()) {
            List<AgentCommand> commands = WarehouseEtlCommandFactory.materializeDraft(
                    plan, userMessage, plan.getStartDatasetId());
            events.add(WarehouseEtlCommandFactory.warehouseEtlEvent(commands));
            String layerNote = buildLayerNote(plan);
            return AgentResponse.builder()
                    .replyText("目标分层 " + layerNote + "。已通过 Harness 下发 ETL 建仓命令，将自动生成草案并提交审批。")
                    .agentUsed(AgentType.ANALYTICS)
                    .events(events)
                    .commands(commands)
                    .build();
        }
        EtlFlow flow = etlFlowGraphMaterializer.saveWarehouseDraft(
                plan, userMessage, "问数建仓-" + sessionId, sessionId, null, plan.getStartDatasetId());
        boolean sync = shouldSyncWorkflow(sessionId, fromAnalyticsPlanner);
        if (sync) {
            SessionFlowSlots.track(harnessSessionService, sessionId, flow.getId());
            FlowAnalyticsQuerySlots.bindQuestion(harnessSessionService, sessionId, flow.getId(), userMessage);
            harnessSessionService.mergeSlots(sessionId, Map.of(
                    "plannerPendingQuestion", userMessage,
                    "plannerFlowId", flow.getId(),
                    "plannerAwaitingEtl", true,
                    "activeFlowId", flow.getId(),
                    WorkflowRunCoordinator.SLOT_AWAITING_BUILD_CONFIRM, false,
                    WorkflowRunCoordinator.SLOT_AWAITING_CLARIFY, false));
            workflowTimelineService.updateStep(sessionId, "etl_draft", "success",
                    "ETL 草案 #" + flow.getId(), Map.of("flowId", flow.getId()));
            workflowTimelineService.updateStep(sessionId, "approval", "waiting_user",
                    "审改画布后提交审批并 FULL 运行", Map.of("flowId", flow.getId()));
            workflowTimelineService.updateStep(sessionId, "etl_run", "pending", "等待 FULL 运行", Map.of("flowId", flow.getId()));
            workflowTimelineService.updateStep(sessionId, "analytics_chart", "pending", "ETL 完成后自动问数", Map.of());
        }
        events.add(ConversationEvent.builder()
                .type("flow_draft_ready")
                .payload(Map.of("flowId", flow.getId(), "status", flow.getStatus(),
                        "awaitingResume", sync && askReadyProperties.isAutoResumeAfterEtl()))
                .build());
        String layerNote = buildLayerNote(plan);
        String reply = sync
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

    private static boolean shouldSyncWorkflow(String sessionId, boolean fromAnalyticsPlanner) {
        return fromAnalyticsPlanner || StringUtils.hasText(sessionId);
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
                        "message", "指标已识别，数仓分层未就绪：需先清洗入仓后再问数"))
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
        m.put("reuseDatasetByLayer", WarehouseBuildPlanMaps.longKeyDatasetIds(plan.getReuseDatasetByLayer()));
        m.put("confidence", plan.getConfidence());
        m.put("missingLayers", plan.getMissingLayers());
        m.put("skipLayers", plan.getSkipLayers());
        m.put("evidence", plan.getEvidence());
        return m;
    }

}