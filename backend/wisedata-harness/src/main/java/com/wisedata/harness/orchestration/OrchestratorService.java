package com.wisedata.harness.orchestration;

import com.wisedata.common.event.IngestJobCompletedEvent;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.analytics.FlywheelEventRecorder;
import com.wisedata.core.entity.ConversationMessage;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.conversation.ConversationSummaryService;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.workflow.WorkflowRunCoordinator;
import com.wisedata.harness.workflow.WorkflowTimelineService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrchestratorService {

    private final HarnessDispatchPipeline pipeline;
    private final HarnessSessionService sessionService;
    private final ConversationSummaryService conversationSummaryService;
    private final WorkflowTimelineService workflowTimelineService;
    private final ObjectMapper objectMapper;
    private final FlywheelEventRecorder flywheelEventRecorder;
    private final AgentRunGate agentRunGate;

    public AgentResponse dispatch(AgentRequest request) {
        log.info("Orchestrator dispatch session={}", request.getSessionId());
        return agentRunGate.call(request.getSessionId(), () -> {
            AgentResponse response = pipeline.dispatch(request);
            pipeline.persistTurn(request, response, objectMapper);
            conversationSummaryService.maybeRefreshSummary(request.getSessionId());
            return response;
        });
    }

    /**
     * 用户在 Workflow 侧点击「确认问数」：不新增用户消息行，执行原问题的 Analytics 路径。
     */
    /**
     * 仅复检指标与数据就绪，不执行 SQL。
     */
    public AgentResponse dispatchRecheckAsk(String sessionKey) {
        Map<String, Object> slots = sessionService.getSlots(sessionKey);
        Object runId = slots.get(WorkflowRunCoordinator.SLOT_WORKFLOW_RUN_ID);
        String question = resolvePendingQuestion(sessionKey, slots);
        if (!StringUtils.hasText(question)) {
            throw new BizException("没有待检查的问数问题，请先在对话中提问");
        }
        Map<String, Object> constraints = new HashMap<>();
        constraints.put("recheckAskOnly", true);
        constraints.put("recheckAskTurn", true);
        if (runId != null) {
            constraints.put("workflowRunId", runId);
        }
        AgentRequest request = AgentRequest.builder()
                .sessionId(sessionKey)
                .userMessage(question)
                .triggerBy("recheck-ask")
                .constraints(constraints)
                .build();
        log.info("Orchestrator recheck-ask session={} questionLen={}", sessionKey, question.length());
        return agentRunGate.call(sessionKey, () -> {
            AgentResponse response = pipeline.dispatch(request);
            pipeline.persistTurn(request, response, objectMapper);
            conversationSummaryService.maybeRefreshSummary(sessionKey);
            return response;
        });
    }

    public AgentResponse dispatchConfirmAsk(String sessionKey) {
        Map<String, Object> slots = sessionService.getSlots(sessionKey);
        Object runId = slots.get(WorkflowRunCoordinator.SLOT_WORKFLOW_RUN_ID);
        String question = resolvePendingQuestion(sessionKey, slots);
        if (!StringUtils.hasText(question)) {
            throw new BizException("没有待确认的问数问题，请先在对话中提问");
        }
        Map<String, Object> constraints = new HashMap<>();
        constraints.put("confirmExecuteAsk", true);
        constraints.put("confirmAskTurn", true);
        if (runId != null) {
            constraints.put("workflowRunId", runId);
        }
        AgentRequest request = AgentRequest.builder()
                .sessionId(sessionKey)
                .userMessage(question)
                .triggerBy("confirm-ask")
                .constraints(constraints)
                .build();
        log.info("Orchestrator confirm-ask session={} questionLen={}", sessionKey, question.length());
        return agentRunGate.call(sessionKey, () -> {
            if (etlRunSucceeded(sessionKey)) {
                sessionService.mergeSlots(sessionKey, Map.of("plannerSkipReadinessOnce", true));
            }
            AgentResponse response = pipeline.dispatch(request);
            pipeline.persistTurn(request, response, objectMapper);
            conversationSummaryService.maybeRefreshSummary(sessionKey);
            return response;
        });
    }

    /**
     * ETL 完成后续跑原问数：不再追加用户消息行，仅追加助手答复。
     */
    public AgentResponse dispatchPlannerResume(String sessionKey, String userMessage, Long flowId, Long etlJobRunId) {
        log.info("Orchestrator planner-resume session={} flowId={} jobRunId={}", sessionKey, flowId, etlJobRunId);
        AgentRequest request = AgentRequest.builder()
                .sessionId(sessionKey)
                .userMessage(userMessage)
                .triggerBy("planner-resume")
                .constraints(Map.of("plannerResume", true))
                .build();
        return agentRunGate.call(sessionKey, () -> {
            AgentResponse response = pipeline.dispatch(request);
            var events = new java.util.ArrayList<ConversationEvent>();
            events.add(ConversationEvent.builder()
                    .type("analytics_resumed")
                    .payload(Map.of(
                            "flowId", flowId,
                            "etlJobRunId", etlJobRunId,
                            "originalQuestion", userMessage))
                    .build());
            if (response.getEvents() != null) {
                events.addAll(response.getEvents());
            }
            response.setEvents(events);
            pipeline.persistTurn(request, response, objectMapper);
            conversationSummaryService.maybeRefreshSummary(sessionKey);
            return response;
        });
    }

    public AgentResponse dispatchLoopWake(AgentRequest request, ObjectMapper mapper) {
        return agentRunGate.call(request.getSessionId(), () -> {
            AgentResponse response = pipeline.dispatch(request);
            pipeline.persistTurn(request, response, mapper);
            conversationSummaryService.maybeRefreshSummary(request.getSessionId());
            return response;
        });
    }

    @EventListener
    public void onIngestCompleted(IngestJobCompletedEvent event) {
        if (event.getSessionId() == null || event.getSessionId().isBlank()) {
            return;
        }
        sessionService.mergeSlots(event.getSessionId(), Map.of(
                "lastIngestJobId", event.getIngestJobId(),
                "activeVolumeId", event.getVolumeId()
        ));
        flywheelEventRecorder.recordIngestLifecycle(event.getSessionId(), "completed",
                Map.of("ingestJobId", event.getIngestJobId(), "volumeId", event.getVolumeId()));
        log.info("ingest completed for session {} job {}", event.getSessionId(), event.getIngestJobId());
    }

    private String resolvePendingQuestion(String sessionKey, Map<String, Object> slots) {
        Object pending = slots.get("plannerPendingQuestion");
        if (pending != null && StringUtils.hasText(pending.toString())) {
            return pending.toString().trim();
        }
        List<ConversationMessage> messages = sessionService.listMessages(sessionKey);
        for (int i = messages.size() - 1; i >= 0; i--) {
            ConversationMessage m = messages.get(i);
            if ("user".equalsIgnoreCase(m.getRole()) && StringUtils.hasText(m.getContent())) {
                return m.getContent().trim();
            }
        }
        return null;
    }

    private boolean etlRunSucceeded(String sessionKey) {
        for (Map<String, Object> step : workflowTimelineService.timeline(sessionKey)) {
            if ("etl_run".equals(step.get("id")) && "success".equals(String.valueOf(step.get("status")))) {
                return true;
            }
        }
        return false;
    }
}