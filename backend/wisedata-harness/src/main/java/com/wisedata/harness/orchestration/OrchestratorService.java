package com.wisedata.harness.orchestration;

import com.wisedata.common.event.IngestJobCompletedEvent;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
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