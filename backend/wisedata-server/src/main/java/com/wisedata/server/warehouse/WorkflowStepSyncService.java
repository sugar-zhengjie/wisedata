package com.wisedata.server.warehouse;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.enums.EtlFlowStatus;
import com.wisedata.common.enums.JobRunStatus;
import com.wisedata.common.enums.RunMode;
import com.wisedata.common.event.EtlFlowRunCompletedEvent;
import com.wisedata.core.entity.ConversationMessage;
import com.wisedata.core.entity.EtlFlow;
import com.wisedata.core.entity.EtlJobRun;
import com.wisedata.harness.session.SessionFlowSlots;
import com.wisedata.core.analytics.BiReportIntent;
import com.wisedata.core.analytics.dto.ChartSpec;
import com.wisedata.core.mapper.EtlFlowMapper;
import com.wisedata.core.mapper.EtlJobRunMapper;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.server.bi.BiChartService;
import com.wisedata.harness.workflow.ConversationChartProbe;
import com.wisedata.harness.workflow.WorkflowTimelineService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 问数业务步骤按 ETL 流程与作业运行真实状态对齐（含画布直连 FULL、BI 报表是否已落库）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowStepSyncService {

    private final HarnessSessionService harnessSessionService;
    private final WorkflowTimelineService workflowTimelineService;
    private final EtlFlowMapper etlFlowMapper;
    private final EtlJobRunMapper etlJobRunMapper;
    private final BiChartService biChartService;
    private final PlannerResumeService plannerResumeService;
    private final HarnessBiDashboardFollowUpService harnessBiDashboardFollowUpService;
    private final com.wisedata.core.project.PlatformProjectService platformProjectService;
    private final com.wisedata.server.etl.EtlFlowAutoRunService etlFlowAutoRunService;

    @EventListener
    public void onEtlFlowRunCompleted(EtlFlowRunCompletedEvent event) {
        if (!StringUtils.hasText(event.getSessionKey()) || event.getRunMode() != RunMode.FULL) {
            return;
        }
        String sessionKey = event.getSessionKey();
        Map<String, Object> slots = harnessSessionService.getSlots(sessionKey);
        List<Map<String, Object>> steps = workflowTimelineService.timeline(sessionKey);
        if (steps.isEmpty()) {
            return;
        }
        Long timelineFlow = flowIdFrom(steps, slots);
        if (timelineFlow == null || event.getFlowId() == null || !timelineFlow.equals(event.getFlowId())) {
            return;
        }
        applyJobRunToTimeline(sessionKey, event.getFlowId(), event.getEtlJobRunId(),
                event.isSuccess(), event.getErrorMsg());
        settleChartStep(sessionKey);
    }

    public void syncFromFlow(String sessionKey) {
        if (!StringUtils.hasText(sessionKey)) {
            return;
        }
        settleChartStep(sessionKey);
        maybeStartDashboardFollowUp(sessionKey);
        Map<String, Object> slots = harnessSessionService.getSlots(sessionKey);
        backfillPipelineFromSlots(sessionKey, slots);
        List<Map<String, Object>> steps = workflowTimelineService.timeline(sessionKey);
        if (steps.isEmpty()) {
            return;
        }
        Long liveFlow = flowIdFrom(steps, slots);
        Long flowId = liveFlow != null ? liveFlow : resolveFlowIdForSession(sessionKey, slots);
        if (flowId == null) {
            flowId = resolveFlowIdForSession(sessionKey, slots);
        }
        if (flowId == null) {
            return;
        }
        syncLatestFullJobRun(sessionKey, flowId);
        repairFlowSessionBinding(sessionKey, flowId);
        EtlJobRun latestFull = latestFullRun(flowId);
        if (jobSuccess(latestFull)) {
            plannerResumeService.tryDeferredResume(sessionKey, flowId);
        }
        steps = workflowTimelineService.timeline(sessionKey);
        EtlFlow flow = etlFlowMapper.selectById(flowId);
        if (flow == null || flow.getStatus() == null) {
            return;
        }
        boolean flowOnLive = flowId.equals(flowIdFrom(steps, slots));
        if (!flowOnLive) {
            syncFlowStatusToHistoryOnly(sessionKey, flowId, flow);
            settleChartStepForFlow(sessionKey, flowId);
            return;
        }
        log.debug("Workflow sync session={} flowId={} flowStatus={}", sessionKey, flowId, flow.getStatus());
        EtlFlowStatus status;
        try {
            status = EtlFlowStatus.from(flow.getStatus());
        } catch (IllegalArgumentException ex) {
            return;
        }
        String approval = stepStatus(steps, "approval");
        String etl = stepStatus(steps, "etl_run");
        boolean etlSettled = "success".equals(etl) || "failed".equals(etl) || "running".equals(etl);
        Map<String, Object> meta = Map.of("flowId", flowId);

        if (status == EtlFlowStatus.PENDING_APPROVAL) {
            if (projectAutoApproves(flow)) {
                if (!"running".equals(approval)) {
                    workflowTimelineService.updateStep(sessionKey, "approval", "running",
                            "项目已关闭审批，正在自动通过", meta);
                }
                return;
            }
            if (!"waiting_user".equals(approval) || !"已提交，请在治理审批中通过".equals(stepSummary(steps, "approval"))) {
                workflowTimelineService.updateStep(sessionKey, "approval", "waiting_user",
                        "已提交，请在治理审批中通过", meta);
            }
            return;
        }
        if (status == EtlFlowStatus.REJECTED) {
            if (!"failed".equals(approval)) {
                workflowTimelineService.updateStep(sessionKey, "approval", "failed",
                        "审批已驳回，请改画布后重新提交", meta);
            }
            return;
        }
        if (status == EtlFlowStatus.APPROVED && projectAutoApproves(flow)
                && latestFullRun(flowId) == null && !"failed".equals(etl)) {
            if (!"success".equals(approval)) {
                workflowTimelineService.updateStep(sessionKey, "approval", "success",
                        "项目已关闭审批，已自动通过", meta);
            }
            workflowTimelineService.updateStep(sessionKey, "etl_run", "running",
                    "正在自动全量运行", meta);
            etlFlowAutoRunService.scheduleFullIfApproved(flowId, flow.getProjectId(), "buddy-ask-pipeline");
            settleChartStep(sessionKey);
            return;
        }
        if (status == EtlFlowStatus.APPROVED && etlSettled) {
            settleChartStep(sessionKey);
            return;
        }
        if (status == EtlFlowStatus.APPROVED) {
            if (!"success".equals(approval)) {
                workflowTimelineService.updateStep(sessionKey, "approval", "success", "已审批通过", meta);
            }
            if (!"waiting_user".equals(etl) && !"success".equals(etl) && !"running".equals(etl)) {
                workflowTimelineService.updateStep(sessionKey, "etl_run", "waiting_user",
                        "已审批通过，请打开画布执行全量运行", meta);
            }
        }
        settleChartStep(sessionKey);
    }

    private boolean projectAutoApproves(EtlFlow flow) {
        return flow != null && platformProjectService.isEtlAutoApprove(flow.getProjectId());
    }

    private void syncFlowStatusToHistoryOnly(String sessionKey, Long flowId, EtlFlow flow) {
        EtlFlowStatus status;
        try {
            status = EtlFlowStatus.from(flow.getStatus());
        } catch (IllegalArgumentException ex) {
            return;
        }
        Map<String, Object> meta = Map.of("flowId", flowId);
        if (status == EtlFlowStatus.PENDING_APPROVAL) {
            workflowTimelineService.applyPipelineStepForFlow(sessionKey, flowId, "approval", "waiting_user",
                    "已提交，请在治理审批中通过", meta);
        } else if (status == EtlFlowStatus.REJECTED) {
            workflowTimelineService.applyPipelineStepForFlow(sessionKey, flowId, "approval", "failed",
                    "审批已驳回，请改画布后重新提交", meta);
        } else if (status == EtlFlowStatus.APPROVED) {
            workflowTimelineService.applyPipelineStepForFlow(sessionKey, flowId, "approval", "success",
                    "已审批通过", meta);
        }
    }

    private void settleChartStepForFlow(String sessionKey, Long flowId) {
        boolean resumed = harnessSessionService.listMessages(sessionKey).stream()
                .anyMatch(m -> containsEvent(m, "analytics_resumed"));
        List<ConversationMessage> flowMsgs = harnessSessionService.listMessages(sessionKey);
        boolean chart = ConversationChartProbe.hasChartSinceLastUserMessage(flowMsgs);
        if (!chart && !ConversationChartProbe.clarifySinceLastUserWithoutChart(flowMsgs)) {
            ChartSpec saved = biChartService.ensureChartSaved(sessionKey);
            chart = saved != null;
        }
        EtlJobRun latest = latestFullRun(flowId);
        boolean etlDone = jobSuccess(latest);
        if (chart) {
            Object pending = harnessSessionService.getSlots(sessionKey).get("plannerPendingQuestion");
            BiReportIntent intent = BiReportIntent.parse(pending != null ? pending.toString() : null);
            String nextSummary = intent.specified()
                    ? "已按提示制作报表（" + intent.describe() + "），请到 BI 报表查看"
                    : "未指定报表，已按当前结果自动匹配，请到 BI 报表查看";
            workflowTimelineService.applyPipelineStepForFlow(sessionKey, flowId, "analytics_chart", "success",
                    nextSummary, Map.of());
        } else if (etlDone && !resumed) {
            workflowTimelineService.applyPipelineStepForFlow(sessionKey, flowId, "analytics_chart", "running",
                    "ETL 已完成，正在续跑问数…", Map.of("flowId", flowId));
        }
    }

    private void repairFlowSessionBinding(String sessionKey, Long flowId) {
        EtlFlow flow = etlFlowMapper.selectById(flowId);
        if (flow == null) {
            return;
        }
        if (!StringUtils.hasText(flow.getSourceSessionKey())) {
            flow.setSourceSessionKey(sessionKey);
            etlFlowMapper.updateById(flow);
        }
    }

    private void syncLatestFullJobRun(String sessionKey, Long flowId) {
        EtlJobRun latest = latestFullRun(flowId);
        if (latest == null) {
            return;
        }
        if (jobSuccess(latest)) {
            applyJobRunToTimeline(sessionKey, flowId, latest.getId(), true, latest.getErrorMsg());
            return;
        }
        JobRunStatus st = parseJobStatus(latest.getStatus());
        List<Map<String, Object>> steps = workflowTimelineService.timeline(sessionKey);
        String etl = stepStatus(steps, "etl_run");
        Map<String, Object> meta = Map.of("flowId", flowId, "etlJobRunId", latest.getId());
        if (st == JobRunStatus.RUNNING && !"success".equals(etl)) {
            workflowTimelineService.applyPipelineStepForFlow(sessionKey, flowId, "etl_run", "running",
                    "FULL 运行中…", meta);
        } else if (st == JobRunStatus.FAILED) {
            applyJobRunToTimeline(sessionKey, flowId, latest.getId(), false, latest.getErrorMsg());
        }
    }

    private static JobRunStatus parseJobStatus(String raw) {
        if (raw == null) {
            return JobRunStatus.PENDING;
        }
        try {
            return JobRunStatus.valueOf(raw);
        } catch (IllegalArgumentException ex) {
            return JobRunStatus.PENDING;
        }
    }

    private void applyJobRunToTimeline(String sessionKey, Long flowId, Long jobRunId,
                                       boolean success, String errorMsg) {
        Map<String, Object> meta = new HashMap<>();
        meta.put("flowId", flowId);
        if (jobRunId != null) {
            meta.put("etlJobRunId", jobRunId);
        }
        if (success) {
            workflowTimelineService.applyPipelineStepForFlow(sessionKey, flowId, "etl_run", "success",
                    "FULL 运行成功" + (jobRunId != null ? "（作业 #" + jobRunId + "）" : ""), meta);
            workflowTimelineService.applyPipelineStepForFlow(sessionKey, flowId, "approval", "success",
                    "已在画布执行全量运行", meta);
            return;
        }
        if (StringUtils.hasText(errorMsg)) {
            workflowTimelineService.applyPipelineStepForFlow(sessionKey, flowId, "etl_run", "failed",
                    errorMsg, meta);
        }
    }

    private EtlJobRun latestFullRun(Long flowId) {
        return etlJobRunMapper.selectOne(new LambdaQueryWrapper<EtlJobRun>()
                .eq(EtlJobRun::getFlowId, flowId)
                .eq(EtlJobRun::getRunMode, RunMode.FULL.name())
                .orderByDesc(EtlJobRun::getId)
                .last("LIMIT 1"));
    }

    private static boolean jobSuccess(EtlJobRun run) {
        if (run == null || run.getStatus() == null) {
            return false;
        }
        try {
            return JobRunStatus.valueOf(run.getStatus()) == JobRunStatus.SUCCESS;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private void settleChartStep(String sessionKey) {
        List<Map<String, Object>> steps = workflowTimelineService.timeline(sessionKey);
        if ("success".equals(stepStatus(steps, "analytics_chart"))) {
            maybeStartDashboardFollowUp(sessionKey);
        }
        String status = stepStatus(steps, "analytics_chart");
        String summary = stepSummary(steps, "analytics_chart");
        boolean missing = "running".equals(status) || "pending".equals(status)
                || (summary != null && (summary.contains("没有图表") || summary.contains("没有报表")));
        if (!missing) {
            return;
        }
        List<ConversationMessage> messages = harnessSessionService.listMessages(sessionKey);
        boolean resumed = messages.stream().anyMatch(m -> containsEvent(m, "analytics_resumed"));
        boolean chart = ConversationChartProbe.hasChartSinceLastUserMessage(messages);
        boolean clarifyBlocked = ConversationChartProbe.clarifySinceLastUserWithoutChart(messages);
        String etl = stepStatus(steps, "etl_run");
        boolean etlDone = "success".equals(etl) || "skipped".equals(etl);
        if ("running".equals(status) && !etlDone && !resumed && !chart) {
            return;
        }
        if (clarifyBlocked) {
            return;
        }
        if (!chart) {
            ChartSpec saved = biChartService.ensureChartSaved(sessionKey);
            chart = saved != null;
        }
        if (chart) {
            Object pending = harnessSessionService.getSlots(sessionKey).get("plannerPendingQuestion");
            BiReportIntent intent = BiReportIntent.parse(pending != null ? pending.toString() : null);
            String nextSummary = intent.specified()
                    ? "已按提示制作报表（" + intent.describe() + "），请到 BI 报表查看"
                    : "未指定报表，已按当前结果自动匹配，请到 BI 报表查看";
            workflowTimelineService.updateStep(sessionKey, "analytics_chart", "success", nextSummary, Map.of());
            maybeStartDashboardFollowUp(sessionKey);
        } else if (etlDone && !chart && !resumed
                && ("running".equals(status) || "pending".equals(status))) {
            workflowTimelineService.updateStep(sessionKey, "analytics_chart", "running",
                    "ETL 已完成，正在续跑问数…", Map.of());
        } else if (etlDone && chart && !"success".equals(status)) {
            workflowTimelineService.updateStep(sessionKey, "analytics_chart", "success",
                    "已生成报表，请到 BI 报表查看", Map.of());
            maybeStartDashboardFollowUp(sessionKey);
        }
    }

    private void maybeStartDashboardFollowUp(String sessionKey) {
        List<Map<String, Object>> steps = workflowTimelineService.timeline(sessionKey);
        if (!"success".equals(stepStatus(steps, "analytics_chart"))) {
            return;
        }
        String dashStatus = stepStatus(steps, "bi_dashboard");
        if ("success".equals(dashStatus) || "running".equals(dashStatus)) {
            return;
        }
        Object pending = harnessSessionService.getSlots(sessionKey).get("plannerPendingQuestion");
        String question = pending != null ? pending.toString() : null;
        harnessBiDashboardFollowUpService.afterChartSaved(sessionKey, question, null);
    }

    private static boolean containsEvent(ConversationMessage message, String type) {
        return message.getEventsJson() != null && message.getEventsJson().contains("\"" + type + "\"");
    }

    /**
     * 规划器已生成草案但时间线未落库（或会话槽有 flowId 而步骤仍停在「理解问题」）时，从 slot 补全业务步骤。
     */
    private void backfillPipelineFromSlots(String sessionKey, Map<String, Object> slots) {
        Long flowId = resolveFlowIdForSession(sessionKey, slots);
        if (flowId == null) {
            return;
        }
        List<Map<String, Object>> steps = workflowTimelineService.timeline(sessionKey);
        if (steps.isEmpty()) {
            return;
        }
        Long onLive = flowIdFrom(steps, slots);
        if (onLive != null && !onLive.equals(flowId)) {
            return;
        }
        String etlDraft = stepStatus(steps, "etl_draft");
        String approval = stepStatus(steps, "approval");
        boolean pipelineUnsettled = "pending".equals(etlDraft) || "skipped".equals(etlDraft)
                || "pending".equals(approval) || "skipped".equals(approval);
        if (!pipelineUnsettled) {
            Long existing = flowIdFrom(steps, slots);
            if (existing != null && existing.equals(flowId)) {
                return;
            }
        }
        String readiness = stepStatus(steps, "readiness");
        Map<String, Object> meta = Map.of("flowId", flowId);
        if ("pending".equals(readiness) || "skipped".equals(readiness)) {
            workflowTimelineService.updateStep(sessionKey, "readiness", "success", "需建仓后再问数", Map.of());
        }
        String plan = stepStatus(steps, "plan");
        if ("pending".equals(plan) || "skipped".equals(plan)) {
            Map<String, Object> draft = workflowTimelineService.getPlanDraft(sessionKey);
            String planSummary = draft.isEmpty()
                    ? "FULL 建仓"
                    : String.valueOf(draft.getOrDefault("action", "FULL")) + " · "
                    + draft.getOrDefault("buildLayers", "");
            workflowTimelineService.updateStep(sessionKey, "plan", "success", planSummary, Map.of());
        }
        if ("pending".equals(etlDraft) || "skipped".equals(etlDraft)) {
            workflowTimelineService.updateStep(sessionKey, "etl_draft", "success",
                    "ETL 草案 #" + flowId, meta);
        }
        if ("pending".equals(approval) || "skipped".equals(approval)) {
            EtlFlow flow = etlFlowMapper.selectById(flowId);
            if (flow != null && flow.getStatus() != null) {
                try {
                    EtlFlowStatus st = EtlFlowStatus.from(flow.getStatus());
                    if (st == EtlFlowStatus.PENDING_APPROVAL) {
                        workflowTimelineService.updateStep(sessionKey, "approval", "waiting_user",
                                "已提交，请在治理审批中通过", meta);
                    } else if (st == EtlFlowStatus.APPROVED) {
                        workflowTimelineService.updateStep(sessionKey, "approval", "success", "已审批通过", meta);
                    } else if (st == EtlFlowStatus.DRAFT) {
                        workflowTimelineService.updateStep(sessionKey, "approval", "waiting_user",
                                "审改画布后提交审批并 FULL 运行", meta);
                    }
                } catch (IllegalArgumentException ignored) {
                    workflowTimelineService.updateStep(sessionKey, "approval", "waiting_user",
                            "审改画布后提交审批并 FULL 运行", meta);
                }
            } else {
                workflowTimelineService.updateStep(sessionKey, "approval", "waiting_user",
                        "审改画布后提交审批并 FULL 运行", meta);
            }
        }
        String etlRun = stepStatus(steps, "etl_run");
        if ("pending".equals(etlRun) || "skipped".equals(etlRun)) {
            workflowTimelineService.updateStep(sessionKey, "etl_run", "pending", "等待 FULL 运行", meta);
        }
        String chart = stepStatus(steps, "analytics_chart");
        if ("pending".equals(chart)) {
            workflowTimelineService.updateStep(sessionKey, "analytics_chart", "pending", "ETL 完成后自动问数", Map.of());
        }
    }

    private Long resolveFlowIdForSession(String sessionKey, Map<String, Object> slots) {
        Long flowId = longVal(slots.get("plannerFlowId"));
        if (flowId == null) {
            flowId = longVal(slots.get("activeFlowId"));
        }
        if (flowId == null) {
            List<Long> tracked = SessionFlowSlots.list(harnessSessionService, sessionKey);
            if (!tracked.isEmpty()) {
                flowId = tracked.get(tracked.size() - 1);
            }
        }
        if (flowId == null) {
            EtlFlow bySession = etlFlowMapper.selectOne(new LambdaQueryWrapper<EtlFlow>()
                    .eq(EtlFlow::getSourceSessionKey, sessionKey)
                    .orderByDesc(EtlFlow::getId)
                    .last("LIMIT 1"));
            if (bySession != null) {
                flowId = bySession.getId();
            }
        }
        if (flowId != null && longVal(slots.get("plannerFlowId")) == null) {
            harnessSessionService.mergeSlots(sessionKey, Map.of(
                    "plannerFlowId", flowId,
                    "activeFlowId", flowId));
        }
        return flowId;
    }

    private static Long flowIdFrom(List<Map<String, Object>> steps, Map<String, Object> slots) {
        Long planner = longVal(slots.get("plannerFlowId"));
        if (planner != null) {
            return planner;
        }
        for (String id : List.of("etl_run", "approval", "etl_draft")) {
            Long fromStep = longVal(meta(steps, id).get("flowId"));
            if (fromStep != null) {
                return fromStep;
            }
        }
        Long active = longVal(slots.get("activeFlowId"));
        if (active != null) {
            return active;
        }
        return null;
    }

    private static boolean etlPipelineActive(List<Map<String, Object>> steps) {
        for (String id : List.of("etl_draft", "approval", "etl_run")) {
            String st = stepStatus(steps, id);
            if (!st.isEmpty() && !"pending".equals(st) && !"skipped".equals(st)) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, Object> meta(List<Map<String, Object>> steps, String id) {
        for (Map<String, Object> s : steps) {
            if (id.equals(s.get("id")) && s.get("meta") instanceof Map<?, ?> raw) {
                @SuppressWarnings("unchecked")
                Map<String, Object> meta = (Map<String, Object>) raw;
                return meta;
            }
        }
        return Map.of();
    }

    private static String stepStatus(List<Map<String, Object>> steps, String id) {
        for (Map<String, Object> s : steps) {
            if (id.equals(s.get("id")) && s.get("status") != null) {
                return s.get("status").toString();
            }
        }
        return "";
    }

    private static String stepSummary(List<Map<String, Object>> steps, String id) {
        for (Map<String, Object> s : steps) {
            if (id.equals(s.get("id")) && s.get("summary") != null) {
                return s.get("summary").toString();
            }
        }
        return "";
    }

    private static Long longVal(Object o) {
        if (o instanceof Number n) {
            return n.longValue();
        }
        if (o != null) {
            try {
                return Long.parseLong(o.toString());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}