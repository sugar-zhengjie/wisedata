package com.wisedata.server.controller;

import com.wisedata.common.web.R;
import com.wisedata.core.entity.ConversationMessage;
import com.wisedata.core.entity.ConversationSession;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.orchestration.OrchestratorService;
import com.wisedata.harness.session.ConversationSessionItem;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.workflow.WorkflowTimelineService;
import com.wisedata.harness.workflow.WorkflowTraceService;
import com.wisedata.server.warehouse.WorkflowPlanRegenerateService;
import com.wisedata.server.warehouse.WorkflowStepSyncService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@RestController
@RequestMapping("/api/conversation")
@RequiredArgsConstructor
public class ConversationController {

    private final HarnessSessionService sessionService;
    private final OrchestratorService orchestratorService;
    private final ObjectMapper objectMapper;
    private final ExecutorService sseExecutor = Executors.newCachedThreadPool();
    private final WorkflowTimelineService workflowTimelineService;
    private final WorkflowPlanRegenerateService workflowPlanRegenerateService;
    private final WorkflowTraceService workflowTraceService;
    private final WorkflowStepSyncService workflowStepSyncService;

    @PostMapping("/sessions")
    public R<ConversationSession> createSession(@RequestParam(defaultValue = "ui") String triggerBy) {
        return R.ok(sessionService.createSession(triggerBy));
    }

    @GetMapping("/sessions")
    public R<List<ConversationSessionItem>> listSessions(@RequestParam(defaultValue = "40") int limit) {
        return R.ok(sessionService.listRecentUiSessions(limit));
    }

    @GetMapping("/sessions/{sessionKey}/messages")
    public R<List<ConversationMessage>> messages(@PathVariable String sessionKey) {
        return R.ok(sessionService.listMessages(sessionKey));
    }

    @GetMapping("/sessions/{sessionKey}/workflow-steps")
    public R<Map<String, Object>> workflowSteps(@PathVariable String sessionKey) {
        workflowStepSyncService.syncFromFlow(sessionKey);
        return R.ok(Map.of(
                "steps", workflowTimelineService.timeline(sessionKey),
                "planDraft", workflowTimelineService.getPlanDraft(sessionKey),
                "trace", workflowTraceService.trace(sessionKey)));
    }

    @PatchMapping("/sessions/{sessionKey}/workflow-plan")
    public R<Map<String, Object>> patchWorkflowPlan(@PathVariable String sessionKey,
                                                    @RequestBody Map<String, Object> patch) {
        return R.ok(workflowPlanRegenerateService.patchPlan(sessionKey, patch));
    }

    @PostMapping("/sessions/{sessionKey}/workflow-plan/regenerate-flow")
    public R<Map<String, Object>> regenerateWorkflowFlow(@PathVariable String sessionKey) {
        return R.ok(workflowPlanRegenerateService.regenerateFlow(sessionKey));
    }

    @PostMapping("/sessions/{sessionKey}/messages")
    public R<AgentResponse> send(@PathVariable String sessionKey,
                                 @RequestBody Map<String, String> body,
                                 @RequestParam(defaultValue = "ui") String triggerBy) {
        AgentRequest request = AgentRequest.builder()
                .sessionId(sessionKey)
                .userMessage(body.get("message"))
                .triggerBy(triggerBy)
                .principalId(body.getOrDefault("principalId", triggerBy))
                .build();
        return R.ok(orchestratorService.dispatch(request));
    }

    @GetMapping(value = "/sessions/{sessionKey}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable String sessionKey,
                             @RequestParam String message,
                             @RequestParam(defaultValue = "ui") String triggerBy) {
        SseEmitter emitter = new SseEmitter(120_000L);
        sseExecutor.execute(() -> {
            try {
                AgentRequest request = AgentRequest.builder()
                        .sessionId(sessionKey)
                        .userMessage(message)
                        .triggerBy(triggerBy)
                        .build();
                AgentResponse response = orchestratorService.dispatch(request);
                emitter.send(SseEmitter.event().name("message").data(response.getReplyText()));
                if (response.getEvents() != null) {
                    for (var ev : response.getEvents()) {
                        emitter.send(SseEmitter.event().name(ev.getType()).data(objectMapper.writeValueAsString(ev.getPayload())));
                    }
                }
                emitter.complete();
            } catch (IOException e) {
                emitter.completeWithError(e);
            }
        });
        return emitter;
    }
}