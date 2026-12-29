package com.wisedata.server.warehouse;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.AgentType;
import com.wisedata.common.enums.JobRunStatus;
import com.wisedata.common.enums.RunMode;
import com.wisedata.common.event.EtlFlowRunCompletedEvent;
import com.wisedata.core.config.AskReadyProperties;
import com.wisedata.core.entity.ConversationMessage;
import com.wisedata.core.entity.ConversationSession;
import com.wisedata.core.entity.EtlFlow;
import com.wisedata.core.entity.EtlJobRun;
import com.wisedata.core.entity.PlatformProject;
import com.wisedata.core.mapper.EtlFlowMapper;
import com.wisedata.core.mapper.EtlJobRunMapper;
import com.wisedata.harness.orchestration.EtlCompletionResumeHandler;
import com.wisedata.harness.orchestration.AnalyticsIntentMatcher;
import com.wisedata.core.analytics.BiReportIntent;
import com.wisedata.core.analytics.FlywheelEventRecorder;
import com.wisedata.core.analytics.dto.ChartSpec;
import com.wisedata.core.project.PlatformProjectService;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.orchestration.OrchestratorService;
import com.wisedata.harness.session.FlowAnalyticsQuerySlots;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.workflow.WorkflowTimelineService;
import com.wisedata.server.bi.BiChartService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class PlannerResumeService implements EtlCompletionResumeHandler {

    private final AskReadyProperties askReadyProperties;
    private final HarnessSessionService harnessSessionService;
    private final OrchestratorService orchestratorService;
    private final WorkflowTimelineService workflowTimelineService;
    private final BiChartService biChartService;
    private final FlywheelEventRecorder flywheelEventRecorder;
    private final PlatformProjectService platformProjectService;
    private final ObjectMapper objectMapper;
    private final EtlJobRunMapper etlJobRunMapper;
    private final AnalyticsIntentMatcher analyticsIntentMatcher;
    private final EtlFlowMapper etlFlowMapper;

    public static final String SLOT_RESUME_FOR_JOB = "plannerResumeForJobRunId";

    /**
     * 打开 Workflow / 同步时发现 FULL 已成功但重启或缺少 source_session_key 导致未续跑时补偿触发。
     */
    @Async("plannerResumeExecutor")
    public void tryDeferredResume(String sessionKey, Long flowId) {
        if (!askReadyProperties.isAutoResumeAfterEtl() || !StringUtils.hasText(sessionKey) || flowId == null) {
            return;
        }
        EtlFlow flow = etlFlowMapper.selectById(flowId);
        ProjectContext ctx = projectContextForSession(sessionKey, flow);
        if (ctx == null) {
            log.warn("deferred resume skipped: no project for session={} flow={}", sessionKey, flowId);
            return;
        }
        applyProjectContext(ctx);
        try {
            if (alreadyResumedInChat(sessionKey)) {
                return;
            }
            EtlJobRun latest = latestSuccessfulFullRun(flowId);
            if (latest == null) {
                return;
            }
            Map<String, Object> slots = harnessSessionService.getSlots(sessionKey);
            Object attempted = slots.get(SLOT_RESUME_FOR_JOB);
            if (attempted instanceof Number n && n.longValue() == latest.getId()) {
                return;
            }
            recoverPlannerSlots(sessionKey, flowId, slots);
            String question = resolveResumeQuestion(sessionKey, flowId, harnessSessionService.getSlots(sessionKey));
            if (!StringUtils.hasText(question)) {
                log.info("deferred resume skipped: no question session={} flow={}", sessionKey, flowId);
                return;
            }
            if (flow != null && !StringUtils.hasText(flow.getSourceSessionKey())) {
                flow.setSourceSessionKey(sessionKey);
                etlFlowMapper.updateById(flow);
            }
            harnessSessionService.mergeSlots(sessionKey, Map.of(SLOT_RESUME_FOR_JOB, latest.getId()));
            EtlFlowRunCompletedEvent event = new EtlFlowRunCompletedEvent(
                    this, latest.getId(), flowId, sessionKey,
                    flow != null ? flow.getOutputDatasetId() : null,
                    RunMode.FULL, true, null, null, ctx);
            handleResume(event);
        } catch (Exception ex) {
            log.error("deferred resume failed session={} flow={}: {}", sessionKey, flowId, ex.getMessage(), ex);
        } finally {
            ProjectContextHolder.clear();
        }
    }

    @Override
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
        ProjectContext ctx = event.getProjectContext();
        if (ctx == null || ctx.projectId() == null) {
            EtlFlow flow = event.getFlowId() != null ? etlFlowMapper.selectById(event.getFlowId()) : null;
            ctx = projectContextForSession(event.getSessionKey(), flow);
        }
        if (ctx == null) {
            log.warn("planner resume skipped: no project session={} flow={}",
                    event.getSessionKey(), event.getFlowId());
            return;
        }
        applyProjectContext(ctx);
        try {
            handleResume(event);
        } catch (Exception ex) {
            log.error("planner resume failed session={} flow={}: {}",
                    event.getSessionKey(), event.getFlowId(), ex.getMessage(), ex);
            try {
                String msg = "ETL 已完成，但自动续跑问数失败：" + ex.getMessage();
                appendSystemAssistant(event.getSessionKey(), msg, List.of(
                        ConversationEvent.builder()
                                .type("analytics_resume_failed")
                                .payload(Map.of("flowId", event.getFlowId() != null ? event.getFlowId() : 0,
                                        "error", ex.getMessage()))
                                .build()));
                harnessSessionService.mergeSlots(event.getSessionKey(), Map.of("plannerAwaitingEtl", false));
            } catch (Exception notifyEx) {
                log.warn("could not notify resume failure session={}: {}", event.getSessionKey(), notifyEx.getMessage());
            }
        } finally {
            ProjectContextHolder.clear();
        }
    }

    private String resolveResumeQuestion(String sessionKey, Long flowId, Map<String, Object> slots) {
        Object pending = slots.get("plannerPendingQuestion");
        if (pending != null && StringUtils.hasText(pending.toString())) {
            return pending.toString().trim();
        }
        if (flowId != null) {
            Map<String, Object> stored = FlowAnalyticsQuerySlots.get(harnessSessionService, sessionKey, flowId);
            if (stored != null && stored.get("question") != null) {
                String q = stored.get("question").toString().trim();
                if (StringUtils.hasText(q)) {
                    return q;
                }
            }
        }
        List<ConversationMessage> messages = harnessSessionService.listMessages(sessionKey);
        for (int i = messages.size() - 1; i >= 0; i--) {
            ConversationMessage m = messages.get(i);
            if (!"user".equalsIgnoreCase(m.getRole()) || !StringUtils.hasText(m.getContent())) {
                continue;
            }
            String text = m.getContent().trim();
            if (analyticsIntentMatcher.looksLikeAnalytics(text)) {
                return text;
            }
        }
        return null;
    }

    private void recoverPlannerSlots(String sessionKey, Long flowId, Map<String, Object> slots) {
        Map<String, Object> patch = new HashMap<>();
        if (slots.get("plannerFlowId") == null) {
            patch.put("plannerFlowId", flowId);
        }
        if (slots.get("activeFlowId") == null) {
            patch.put("activeFlowId", flowId);
        }
        if (slots.get("plannerPendingQuestion") == null) {
            String q = resolveResumeQuestion(sessionKey, flowId, slots);
            if (StringUtils.hasText(q)) {
                patch.put("plannerPendingQuestion", q);
            }
        }
        if (!patch.isEmpty()) {
            harnessSessionService.mergeSlots(sessionKey, patch);
        }
    }

    private EtlJobRun latestSuccessfulFullRun(Long flowId) {
        EtlJobRun run = etlJobRunMapper.selectOne(new LambdaQueryWrapper<EtlJobRun>()
                .eq(EtlJobRun::getFlowId, flowId)
                .eq(EtlJobRun::getRunMode, RunMode.FULL.name())
                .eq(EtlJobRun::getStatus, JobRunStatus.SUCCESS.name())
                .orderByDesc(EtlJobRun::getId)
                .last("LIMIT 1"));
        return run;
    }

    private boolean alreadyResumedInChat(String sessionKey) {
        return harnessSessionService.listMessages(sessionKey).stream()
                .anyMatch(m -> m.getEventsJson() != null && m.getEventsJson().contains("\"analytics_resumed\""));
    }

    private ProjectContext projectContextForSession(String sessionKey, EtlFlow flow) {
        if (flow != null && flow.getProjectId() != null) {
            PlatformProject p = platformProjectService.requireById(flow.getProjectId());
            return new ProjectContext(p.getId(), p.getCode());
        }
        ConversationSession session = harnessSessionService.findByKey(sessionKey);
        if (session != null && session.getProjectId() != null) {
            PlatformProject p = platformProjectService.requireById(session.getProjectId());
            return new ProjectContext(p.getId(), p.getCode());
        }
        return null;
    }

    private void applyProjectContext(ProjectContext fromEvent) {
        if (fromEvent == null || fromEvent.projectId() == null) {
            return;
        }
        ProjectContext ctx = fromEvent;
        if (!StringUtils.hasText(fromEvent.projectCode())) {
            PlatformProject project = platformProjectService.requireById(fromEvent.projectId());
            ctx = new ProjectContext(project.getId(), project.getCode());
        }
        ProjectContextHolder.set(ctx);
    }

    private void handleResume(EtlFlowRunCompletedEvent event) {
        if (analyticsAwaitingConfirmAsk(event.getSessionKey())) {
            log.debug("skip resume: already awaiting confirm-ask session={}", event.getSessionKey());
            return;
        }
        Map<String, Object> slots = harnessSessionService.getSlots(event.getSessionKey());
        String question = resolveResumeQuestion(event.getSessionKey(), event.getFlowId(), slots);
        if (!StringUtils.hasText(question)) {
            return;
        }
        Object flowSlot = slots.get("plannerFlowId");
        if (flowSlot instanceof Number n && event.getFlowId() != null && n.longValue() != event.getFlowId()) {
            log.debug("skip resume: flowId mismatch session={} expected={} actual={}",
                    event.getSessionKey(), n.longValue(), event.getFlowId());
            return;
        }
        if (flowSlot == null && event.getFlowId() != null) {
            harnessSessionService.mergeSlots(event.getSessionKey(), Map.of("plannerFlowId", event.getFlowId()));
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
            flywheelEventRecorder.recordResume(event.getSessionKey(), false, msg, event.getFlowId());
            return;
        }

        Map<String, Object> patch = new HashMap<>();
        patch.put("plannerAwaitingEtl", false);
        patch.put(com.wisedata.harness.workflow.WorkflowRunCoordinator.SLOT_AWAITING_ASK_CONFIRM, true);
        patch.put("plannerPendingQuestion", question);
        if (event.getOutputDatasetId() != null) {
            patch.put("activeDatasetId", event.getOutputDatasetId());
        }
        harnessSessionService.mergeSlots(event.getSessionKey(), patch);

        Map<String, Object> okMeta = new HashMap<>();
        okMeta.put("flowId", event.getFlowId());
        okMeta.put("etlJobRunId", event.getEtlJobRunId());
        workflowTimelineService.updateStep(event.getSessionKey(), "approval", "success", "审批通过并运行", okMeta);
        workflowTimelineService.updateStep(event.getSessionKey(), "etl_run", "success", "FULL 运行成功", okMeta);
        workflowTimelineService.updateStep(event.getSessionKey(), "analytics_chart", "waiting_user",
                "请点击「确认问数」", Map.of("readyToExecute", true));
        appendSystemAssistant(event.getSessionKey(),
                "ETL 已完成，分层数据已就绪。请在右侧业务步骤中点击「确认问数」，继续分析原问题。",
                List.of(ConversationEvent.builder()
                        .type("ask_confirmation_required")
                        .payload(Map.of("hint", "ETL 完成后确认问数", "originalQuestion", question,
                                "flowId", event.getFlowId()))
                        .build()));
        flywheelEventRecorder.recordResume(event.getSessionKey(), false, "awaiting_confirm_ask", event.getFlowId());
        log.info("planner resume awaiting confirm-ask session={} flow={} run={}",
                event.getSessionKey(), event.getFlowId(), event.getEtlJobRunId());
    }

    private boolean analyticsAwaitingConfirmAsk(String sessionKey) {
        for (Map<String, Object> step : workflowTimelineService.timeline(sessionKey)) {
            if ("analytics_chart".equals(step.get("id")) && "waiting_user".equals(String.valueOf(step.get("status")))) {
                Object meta = step.get("meta");
                if (meta instanceof Map<?, ?> m && Boolean.TRUE.equals(m.get("readyToExecute"))) {
                    return true;
                }
            }
        }
        return false;
    }

    private void appendSystemAssistant(String sessionKey, String text, List<ConversationEvent> events) {
        String eventsJson = null;
        try {
            if (events != null && !events.isEmpty()) {
                eventsJson = objectMapper.writeValueAsString(events);
            }
        } catch (Exception ignored) {
        }
        harnessSessionService.appendMessage(sessionKey, "assistant", text, AgentType.ORCHESTRATOR.name(), eventsJson);
        log.info("planner resume notice session={}: {}", sessionKey, text);
    }
}