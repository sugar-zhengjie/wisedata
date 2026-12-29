package com.wisedata.harness.orchestration;

import com.wisedata.common.enums.AgentType;
import com.wisedata.common.event.EtlFlowRunCompletedEvent;
import com.wisedata.common.event.GovApprovalCreatedEvent;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.harness.workflow.PlannerWorkflowSink;
import com.wisedata.harness.workflow.WorkflowRunCoordinator;
import com.wisedata.harness.workflow.WorkflowTimelineService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Map;

/**
 * Harness 工作流时间线：建仓/审批/ETL 步骤仅由底座更新，领域 Agent 不直接写 timeline。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HarnessWorkflowCoordinator implements PlannerWorkflowSink {

    public static final String WAIT_EVENT_INGEST_COMPLETED = "ingest.completed";
    public static final String WAIT_EVENT_ETL_FLOW_COMPLETED = "etl.flow.completed";
    public static final String WAIT_EVENT_GOV_APPROVAL = "gov.approval.decided";

    private final WorkflowTimelineService workflowTimelineService;
    private final WorkflowRunCoordinator workflowRunCoordinator;

    public void onPrimaryAgentResponse(String sessionId, AgentResponse response) {
        if (!StringUtils.hasText(sessionId) || response == null || response.getEvents() == null) {
            return;
        }
        if (response.getAgentUsed() == AgentType.ANALYTICS) {
            onAnalyticsAgentResponse(sessionId, response);
        } else if (response.getAgentUsed() == AgentType.GOVERNANCE) {
            onGovernanceAgentResponse(sessionId, response);
        } else if (response.getAgentUsed() == AgentType.CATALOG) {
            onCatalogAgentResponse(sessionId, response);
        }
    }

    private void onCatalogAgentResponse(String sessionId, AgentResponse response) {
        if (response.getPlatformJobRefs() != null && !response.getPlatformJobRefs().isEmpty()) {
            workflowTimelineService.updateStep(sessionId, "readiness", "running", "Volume 摄取中…", Map.of());
        }
    }

    private void onAnalyticsAgentResponse(String sessionId, AgentResponse response) {
        for (ConversationEvent event : response.getEvents()) {
            if (event == null || event.getType() == null) {
                continue;
            }
            Map<String, Object> payload = event.getPayload() == null ? Map.of() : event.getPayload();
            switch (event.getType()) {
                case "clarification_required" -> {
                    String userFacing = String.valueOf(payload.getOrDefault("message", "需要补充问题"));
                    workflowTimelineService.updateStep(sessionId, "clarify", "waiting_user", userFacing, Map.of());
                    workflowTimelineService.updateStep(sessionId, "analytics_chart", "pending", "待补充口径", Map.of());
                    workflowRunCoordinator.markAwaitingClarify(sessionId);
                }
                case "chart_spec" -> {
                    Object chart = payload.get("chart");
                    if (!(chart instanceof Map<?, ?> chartMap)) {
                        continue;
                    }
                    String title = chartMap.get("title") != null ? chartMap.get("title").toString() : "查询结果";
                    String chartType = chartMap.get("chartType") != null ? chartMap.get("chartType").toString() : "table";
                    Map<String, Object> meta = new java.util.LinkedHashMap<>();
                    meta.put("chartType", chartType);
                    Object reportId = payload.get("reportId");
                    if (reportId != null) {
                        meta.put("reportId", reportId);
                    }
                    Object workflowRunId = payload.get("workflowRunId");
                    if (workflowRunId != null) {
                        meta.put("workflowRunId", workflowRunId);
                    }
                    String summary = title + " (" + chartType + ")";
                    workflowTimelineService.updateStep(sessionId, "analytics_chart", "success", summary, meta);
                    workflowTimelineService.updateStep(sessionId, "bi_dashboard", "pending", "问数完成后生成看板", Map.of());
                    workflowRunCoordinator.clearAwaitingClarify(sessionId);
                }
                default -> {
                }
            }
        }
    }

    public void onWarehousePipelineStart(String sessionId, String phase) {
        if (!StringUtils.hasText(sessionId)) {
            return;
        }
        workflowTimelineService.updateStep(sessionId, "etl_draft", "running",
                phase == null ? "正在生成 ETL 草案…" : phase, Map.of());
    }

    public void onEtlAgentResponse(String sessionId, AgentResponse etlResponse) {
        if (!StringUtils.hasText(sessionId) || etlResponse == null || etlResponse.getEvents() == null) {
            return;
        }
        for (ConversationEvent event : etlResponse.getEvents()) {
            if (event == null || event.getType() == null) {
                continue;
            }
            Map<String, Object> payload = event.getPayload() == null ? Map.of() : event.getPayload();
            switch (event.getType()) {
                case "etl_draft_created" -> workflowTimelineService.updateStep(sessionId, "etl_draft", "success",
                        "ETL 草案 #" + payload.getOrDefault("flowId", ""), payload);
                case "etl_submitted" -> {
                    String status = String.valueOf(payload.getOrDefault("status", ""));
                    boolean auto = Boolean.TRUE.equals(payload.get("autoApproved"));
                    workflowTimelineService.updateStep(sessionId, "approval", auto ? "success" : "waiting_user",
                            auto ? "项目已关闭审批，已自动通过" : "请审批后 FULL 运行", payload);
                    workflowTimelineService.updateStep(sessionId, "etl_run",
                            auto ? "running" : "pending",
                            auto ? "正在自动全量运行" : "等待 FULL 运行", payload);
                }
                case "etl_run_started" -> workflowTimelineService.updateStep(sessionId, "etl_run", "running",
                        "FULL 运行中", payload);
                case "etl_run_failed" -> workflowTimelineService.updateStep(sessionId, "etl_run", "failed",
                        String.valueOf(payload.getOrDefault("message", "运行失败")), payload);
                case "warehouse_etl_failed" -> workflowTimelineService.updateStep(sessionId, "etl_draft", "failed",
                        String.valueOf(payload.getOrDefault("message", "建仓草案生成失败")), payload);
                default -> {
                }
            }
        }
    }

    @Override
    public void updateStep(String sessionId, String stepId, String status, String summary, Map<String, Object> meta) {
        if (!StringUtils.hasText(sessionId)) {
            return;
        }
        workflowTimelineService.updateStep(sessionId, stepId, status, summary, meta == null ? Map.of() : meta);
    }

    @Override
    public void storePlanDraft(String sessionId, WarehouseBuildPlan plan) {
        if (StringUtils.hasText(sessionId) && plan != null) {
            workflowTimelineService.storePlanDraft(sessionId, plan);
        }
    }

    @Override
    public Object getPlanDraft(String sessionId) {
        return workflowTimelineService.getPlanDraft(sessionId);
    }

    @Override
    public WarehouseBuildPlan planFromDraft(Object draft) {
        if (!(draft instanceof Map<?, ?> raw)) {
            return null;
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> map = (Map<String, Object>) raw;
        return workflowTimelineService.planFromDraft(map);
    }

    @EventListener
    public void onGovApprovalCreated(GovApprovalCreatedEvent event) {
        if ("sem_metric".equals(event.getTargetType())) {
            log.info("metric publish approval created id={} metricId={}", event.getApprovalId(), event.getTargetId());
        }
    }

    public void onGovernanceAgentResponse(String sessionId, AgentResponse response) {
        if (!StringUtils.hasText(sessionId) || response == null || response.getEvents() == null) {
            return;
        }
        for (ConversationEvent event : response.getEvents()) {
            if (event == null || event.getType() == null) {
                continue;
            }
            Map<String, Object> payload = event.getPayload() == null ? Map.of() : event.getPayload();
            if ("gov_metric_submitted".equals(event.getType())) {
                workflowTimelineService.updateStep(sessionId, "approval", "waiting_user",
                        "指标发布待审批 #" + payload.getOrDefault("approvalId", ""), payload);
            } else if ("gov_metric_published".equals(event.getType())) {
                workflowTimelineService.updateStep(sessionId, "approval", "success", "指标已发布", payload);
            }
        }
    }

    @EventListener
    public void onEtlFlowCompleted(EtlFlowRunCompletedEvent event) {
        if (event.getSessionKey() == null || event.getSessionKey().isBlank()) {
            return;
        }
        String sessionId = event.getSessionKey();
        if (event.isSuccess()) {
            workflowTimelineService.updateStep(sessionId, "etl_run", "success", "ETL 完成", Map.of(
                    "flowId", event.getFlowId() == null ? "" : event.getFlowId(),
                    "jobRunId", event.getEtlJobRunId() == null ? "" : event.getEtlJobRunId()));
            workflowTimelineService.updateStep(sessionId, "analytics_chart", "pending", "ETL 完成后自动问数", Map.of());
        } else {
            workflowTimelineService.updateStep(sessionId, "etl_run", "failed",
                    event.getErrorMsg() == null ? "ETL 失败" : event.getErrorMsg(), Map.of());
        }
    }
}