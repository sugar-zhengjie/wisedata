package com.wisedata.server.warehouse;

import com.wisedata.common.enums.AgentType;
import com.wisedata.common.event.EtlFlowRunCompletedEvent;
import com.wisedata.core.config.AskReadyProperties;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.orchestration.OrchestratorService;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.workflow.WorkflowTimelineService;
import com.wisedata.core.analytics.BiReportIntent;
import com.wisedata.core.analytics.dto.ChartSpec;
import com.wisedata.server.bi.BiChartService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class PlannerResumeService {

    private final AskReadyProperties askReadyProperties;
    private final HarnessSessionService harnessSessionService;
    private final OrchestratorService orchestratorService;
    private final WorkflowTimelineService workflowTimelineService;
    private final BiChartService biChartService;

    @Async
    @EventListener
    public void onEtlFlowCompleted(EtlFlowRunCompletedEvent event) {
        if (!askReadyProperties.isAutoResumeAfterEtl()) {
            return;
        }
        if (event.getSessionKey() == null || event.getSessionKey().isBlank()) {
            return;
        }
        if (event.getRunMode() != com.wisedata.common.enums.RunMode.FULL) {
            return;
        }
        Map<String, Object> slots = harnessSessionService.getSlots(event.getSessionKey());
        Object pending = slots.get("plannerPendingQuestion");
        if (pending == null || !StringUtils.hasText(pending.toString())) {
            return;
        }
        Object flowSlot = slots.get("plannerFlowId");
        if (flowSlot instanceof Number n && event.getFlowId() != null && n.longValue() != event.getFlowId()) {
            log.debug("skip resume: flowId mismatch session={} expected={} actual={}",
                    event.getSessionKey(), n.longValue(), event.getFlowId());
            return;
        }

        if (!event.isSuccess()) {
            String msg = "ETL 流程 #" + event.getFlowId() + " 执行未成功，无法自动续跑问数。"
                    + (event.getErrorMsg() != null ? " 原因：" + event.getErrorMsg() : "");
            Map<String, Object> failMeta = new HashMap<>();
            failMeta.put("flowId", event.getFlowId());
            failMeta.put("etlJobRunId", event.getEtlJobRunId());
            if (event.getFailedNodeKey() != null) {
                failMeta.put("failedNodeKey", event.getFailedNodeKey());
            }
            workflowTimelineService.updateStep(event.getSessionKey(), "approval", "success", "已提交运行", failMeta);
            workflowTimelineService.updateStep(event.getSessionKey(), "etl_run", "failed", event.getErrorMsg(), failMeta);
            appendSystemAssistant(event.getSessionKey(), msg, List.of(
                    ConversationEvent.builder()
                            .type("analytics_resume_failed")
                            .payload(Map.of("flowId", event.getFlowId(), "etlJobRunId", event.getEtlJobRunId(),
                                    "error", event.getErrorMsg(),
                                    "failedNodeKey", event.getFailedNodeKey() != null ? event.getFailedNodeKey() : ""))
                            .build()));
            Map<String, Object> patch = new HashMap<>();
            patch.put("plannerAwaitingEtl", false);
            harnessSessionService.mergeSlots(event.getSessionKey(), patch);
            return;
        }

        Map<String, Object> patch = new HashMap<>();
        patch.put("plannerSkipReadinessOnce", true);
        patch.put("plannerAwaitingEtl", false);
        if (event.getOutputDatasetId() != null) {
            patch.put("activeDatasetId", event.getOutputDatasetId());
        }
        harnessSessionService.mergeSlots(event.getSessionKey(), patch);

        Map<String, Object> okMeta = new HashMap<>();
        okMeta.put("flowId", event.getFlowId());
        okMeta.put("etlJobRunId", event.getEtlJobRunId());
        workflowTimelineService.updateStep(event.getSessionKey(), "approval", "success", "审批通过并运行", okMeta);
        workflowTimelineService.updateStep(event.getSessionKey(), "etl_run", "success", "FULL 运行成功", okMeta);
        workflowTimelineService.updateStep(event.getSessionKey(), "analytics_chart", "running", "自动续跑问数…", Map.of());

        AgentResponse response = orchestratorService.dispatchPlannerResume(
                event.getSessionKey(), pending.toString(), event.getFlowId(), event.getEtlJobRunId());
        boolean hasChart = response.getEvents() != null && response.getEvents().stream()
                .anyMatch(ev -> "chart_spec".equals(ev.getType()));
        if (!hasChart) {
            ChartSpec saved = biChartService.ensureChartSaved(event.getSessionKey());
            hasChart = saved != null;
        }
        BiReportIntent intent = BiReportIntent.parse(pending.toString());
        workflowTimelineService.updateStep(event.getSessionKey(), "analytics_chart",
                "success",
                hasChart
                        ? (intent.specified()
                        ? "已按提示制作报表（" + intent.describe() + "），请到 BI 报表查看"
                        : "未指定报表，已按当前结果自动匹配，请到 BI 报表查看")
                        : "续跑已结束，暂时无法生成报表",
                Map.of());
        log.info("planner resume analytics session={} flow={} run={}",
                event.getSessionKey(), event.getFlowId(), event.getEtlJobRunId());
    }

    private void appendSystemAssistant(String sessionKey, String text, List<ConversationEvent> events) {
        harnessSessionService.appendMessage(sessionKey, "assistant", text, AgentType.ORCHESTRATOR.name(), null);
        log.info("planner resume notice session={}: {}", sessionKey, text);
    }
}