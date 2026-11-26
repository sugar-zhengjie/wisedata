package com.wisedata.harness.orchestration;

import com.wisedata.common.event.IngestJobCompletedEvent;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.conversation.ConversationSummaryService;
import com.wisedata.harness.session.HarnessSessionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrchestratorService {

    private final HarnessDispatchPipeline pipeline;
    private final HarnessSessionService sessionService;
    private final ConversationSummaryService conversationSummaryService;
    private final ObjectMapper objectMapper;

    public AgentResponse dispatch(AgentRequest request) {
        AgentResponse response = pipeline.dispatch(request);
        pipeline.persistTurn(request, response, objectMapper);
        conversationSummaryService.maybeRefreshSummary(request.getSessionId());
        return response;
    }

    /**
     * ETL 完成后续跑原问数：不再追加用户消息行，仅追加助手答复。
     */
    public AgentResponse dispatchPlannerResume(String sessionKey, String userMessage, Long flowId, Long etlJobRunId) {
        AgentRequest request = AgentRequest.builder()
                .sessionId(sessionKey)
                .userMessage(userMessage)
                .triggerBy("planner-resume")
                .constraints(Map.of("plannerResume", true))
                .build();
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
        log.info("ingest completed for session {} job {}", event.getSessionId(), event.getIngestJobId());
    }
}