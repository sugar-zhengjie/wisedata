package com.wisedata.server.controller;

import com.wisedata.common.context.ProjectAuthContext;
import com.wisedata.common.context.ProjectAuthContextHolder;
import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.context.UserContext;
import com.wisedata.common.context.UserContextHolder;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.common.web.R;
import com.wisedata.core.entity.ConversationMessage;
import com.wisedata.core.entity.ConversationSession;
import com.wisedata.harness.ask.AskWarehousePreferences;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.orchestration.OrchestratorService;
import com.wisedata.harness.session.ConversationSessionItem;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.workflow.WorkflowTimelineService;
import com.wisedata.harness.workflow.WorkflowTraceService;
import com.wisedata.core.analytics.graph.AskGraphStreamEvent;
import com.wisedata.core.analytics.graph.AskWorkflowGraphProgressHolder;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.server.warehouse.PlannerResumeService;
import com.wisedata.server.warehouse.WorkflowPlanRegenerateService;
import com.wisedata.server.warehouse.WorkflowRoundFocusService;
import com.wisedata.server.warehouse.WorkflowStepSyncService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

@Slf4j
@RestController
@RequestMapping("/api/conversation")
@RequiredArgsConstructor
public class ConversationController {

    private final HarnessSessionService sessionService;
    private final OrchestratorService orchestratorService;
    private final ObjectMapper objectMapper;
    @Qualifier("conversationSseExecutor")
    private final Executor conversationSseExecutor;
    private final WorkflowTimelineService workflowTimelineService;
    private final WorkflowPlanRegenerateService workflowPlanRegenerateService;
    private final WorkflowTraceService workflowTraceService;
    private final WorkflowStepSyncService workflowStepSyncService;
    private final PlannerResumeService plannerResumeService;
    private final WorkflowRoundFocusService workflowRoundFocusService;
    private final AnalyticsProperties analyticsProperties;

    @PostMapping("/sessions")
    public R<ConversationSession> createSession(@RequestParam(defaultValue = "ui") String triggerBy) {
        return R.ok(sessionService.createSession(triggerBy));
    }

    @GetMapping("/sessions")
    public R<PageResult<ConversationSessionItem>> listSessions(@RequestParam(defaultValue = "1") Long page,
                                                                 @RequestParam(defaultValue = "20") Long size) {
        return R.ok(sessionService.pageRecentUiSessions(PageQuery.of(page, size)));
    }

    @GetMapping("/sessions/{sessionKey}")
    public R<ConversationSessionItem> sessionSummary(@PathVariable String sessionKey) {
        return R.ok(sessionService.sessionItem(sessionKey));
    }

    @PatchMapping("/sessions/{sessionKey}")
    public R<ConversationSessionItem> renameSession(@PathVariable String sessionKey,
                                                      @RequestBody Map<String, String> body) {
        String title = body != null ? body.get("title") : null;
        sessionService.renameSession(sessionKey, title);
        return R.ok(sessionService.sessionItem(sessionKey));
    }

    @DeleteMapping("/sessions/{sessionKey}")
    public R<Void> deleteSession(@PathVariable String sessionKey) {
        sessionService.deleteSession(sessionKey);
        return R.ok(null);
    }

    @GetMapping("/sessions/{sessionKey}/messages")
    public R<List<ConversationMessage>> messages(@PathVariable String sessionKey) {
        return R.ok(sessionService.listMessages(sessionKey));
    }

    @GetMapping("/sessions/{sessionKey}/workflow-steps")
    public R<Map<String, Object>> workflowSteps(@PathVariable String sessionKey,
                                                  @RequestParam(required = false) String anchor,
                                                  @RequestParam(required = false) Integer userIndex,
                                                  @RequestParam(required = false) Integer userCount) {
        log.debug("workflow-steps sync session={} anchor={} userIndex={}/{}", sessionKey, anchor, userIndex, userCount);
        boolean viewLive = userCount != null && userCount > 0 && userIndex != null
                && userIndex >= userCount - 1;
        if (userCount == null || userIndex == null) {
            String liveKey = WorkflowTimelineService.anchorKey(
                    understandAnchor(workflowTimelineService.timeline(sessionKey)));
            String anchorKey = anchor == null || anchor.isBlank() ? "" : WorkflowTimelineService.anchorKey(anchor);
            viewLive = !StringUtils.hasText(anchorKey) || anchorKey.equals(liveKey);
        }
        // 有建仓 flow 时每次拉取都对齐审批/ETL 真实状态（避免只看「理解问题」）
        workflowStepSyncService.syncFromFlow(sessionKey);
        Map<String, Object> view;
        if (userCount != null && userCount > 0 && userIndex != null) {
            view = workflowTimelineService.resolveByUserTurnIndex(sessionKey, userIndex, userCount);
        } else {
            view = workflowTimelineService.resolveWorkflowView(sessionKey, anchor);
        }
        boolean archived = Boolean.TRUE.equals(view.get("archived"));
        return R.ok(Map.of(
                "steps", view.getOrDefault("steps", List.of()),
                "planDraft", view.getOrDefault("planDraft", Map.of()),
                "trace", view.getOrDefault("trace", List.of()),
                "archived", archived,
                "anchorMiss", Boolean.TRUE.equals(view.get("anchorMiss"))));
    }

    private static String understandAnchor(List<Map<String, Object>> steps) {
        for (Map<String, Object> s : steps) {
            if ("understand".equals(s.get("id")) && s.get("summary") != null) {
                return s.get("summary").toString();
            }
        }
        return "";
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

    /** ETL FULL 已成功但重启/漏事件未自动续跑时，手动补偿问数 */
    @PostMapping("/sessions/{sessionKey}/resume-after-etl")
    public R<Map<String, String>> resumeAfterEtl(@PathVariable String sessionKey,
                                                  @RequestParam Long flowId) {
        plannerResumeService.tryDeferredResume(sessionKey, flowId);
        workflowStepSyncService.syncFromFlow(sessionKey);
        return R.ok(Map.of("status", "scheduled", "flowId", String.valueOf(flowId)));
    }

    /** 将右侧业务步骤与 slots 切到指定轮（0-based 用户消息序号） */
    @PostMapping("/sessions/{sessionKey}/workflow-focus")
    public R<Map<String, String>> focusWorkflowRound(@PathVariable String sessionKey,
                                                     @RequestBody Map<String, Object> body) {
        Object q = body.get("question");
        Object idx = body.get("userTurnIndex");
        if (q == null || !StringUtils.hasText(q.toString()) || !(idx instanceof Number n)) {
            return R.fail("question and userTurnIndex required");
        }
        workflowRoundFocusService.focus(sessionKey, n.intValue(), q.toString().trim());
        return R.ok(Map.of("status", "ok"));
    }

    /** 仅检查问数前置条件（不执行 SQL） */
    @PostMapping("/sessions/{sessionKey}/recheck-ask")
    public R<AgentResponse> recheckAsk(@PathVariable String sessionKey,
                                       @RequestParam(required = false) String question,
                                       @RequestParam(required = false) Integer userTurnIndex,
                                       @RequestParam(required = false) Boolean autoCreateWarehouse) {
        applyAskWarehousePreferenceParam(sessionKey, autoCreateWarehouse);
        maybeFocusRound(sessionKey, question, userTurnIndex);
        workflowStepSyncService.syncFromFlow(sessionKey);
        return R.ok(orchestratorService.dispatchRecheckAsk(sessionKey));
    }

    /** 「直接问数」：条件满足后执行查询与图表 */
    @PostMapping("/sessions/{sessionKey}/confirm-ask")
    public R<AgentResponse> confirmAsk(@PathVariable String sessionKey,
                                       @RequestParam(required = false) String question,
                                       @RequestParam(required = false) Integer userTurnIndex,
                                       @RequestParam(required = false) Boolean autoCreateWarehouse) {
        applyAskWarehousePreferenceParam(sessionKey, autoCreateWarehouse);
        maybeFocusRound(sessionKey, question, userTurnIndex);
        workflowStepSyncService.syncFromFlow(sessionKey);
        return R.ok(orchestratorService.dispatchConfirmAsk(sessionKey));
    }

    private void maybeFocusRound(String sessionKey, String question, Integer userTurnIndex) {
        if (StringUtils.hasText(question) && userTurnIndex != null && userTurnIndex >= 0) {
            workflowRoundFocusService.focus(sessionKey, userTurnIndex, question.trim());
        }
    }

    private void applyAskWarehousePreferenceParam(String sessionKey, Boolean autoCreateWarehouse) {
        boolean on = Boolean.TRUE.equals(autoCreateWarehouse);
        sessionService.mergeSlots(sessionKey, autonomyPatchForAutoWarehouse(on));
    }

    private static Map<String, Object> autonomyPatchForAutoWarehouse(boolean on) {
        return Map.of(
                AskWarehousePreferences.SLOT_AUTO_CREATE_WAREHOUSE,
                AskWarehousePreferences.slotValue(on),
                com.wisedata.harness.autonomy.HarnessAutonomyPolicy.SLOT_AUTONOMY_LEVEL,
                on ? com.wisedata.harness.autonomy.AgentAutonomyLevel.L2_AUTO_ETL_DRAFT.name()
                        : com.wisedata.harness.autonomy.AgentAutonomyLevel.L1_READ_ONLY_ASK.name());
    }

    private void applyAskPreferences(String sessionKey, Map<String, Object> body) {
        if (body == null) {
            return;
        }
        java.util.Map<String, Object> patch = new java.util.LinkedHashMap<>();
        if (body.containsKey("agentAutonomyLevel")) {
            Object raw = body.get("agentAutonomyLevel");
            com.wisedata.harness.autonomy.AgentAutonomyLevel level =
                    com.wisedata.harness.autonomy.AgentAutonomyLevel.from(raw);
            patch.put(com.wisedata.harness.autonomy.HarnessAutonomyPolicy.SLOT_AUTONOMY_LEVEL, level.name());
            patch.put(AskWarehousePreferences.SLOT_AUTO_CREATE_WAREHOUSE,
                    AskWarehousePreferences.slotValue(level.allowsEtlMaterialize()));
        }
        if (body.containsKey("autoCreateWarehouse") && !body.containsKey("agentAutonomyLevel")) {
            Object raw = body.get("autoCreateWarehouse");
            boolean on = raw instanceof Boolean b ? b : !"false".equalsIgnoreCase(String.valueOf(raw).trim());
            patch.putAll(autonomyPatchForAutoWarehouse(on));
        }
        if (body.containsKey("askExploreReactMode")) {
            Object raw = body.get("askExploreReactMode");
            boolean explore = raw instanceof Boolean b ? b : !"false".equalsIgnoreCase(String.valueOf(raw).trim());
            patch.put(com.wisedata.analytics.explore.AskExploreReactOrchestrator.SLOT_EXPLORE_REACT, explore);
        }
        if (!patch.isEmpty()) {
            sessionService.mergeSlots(sessionKey, patch);
        }
    }

    @PostMapping("/sessions/{sessionKey}/messages")
    public R<AgentResponse> send(@PathVariable String sessionKey,
                                 @RequestBody Map<String, Object> body,
                                 @RequestParam(defaultValue = "ui") String triggerBy) {
        String message = body == null || body.get("message") == null ? null : body.get("message").toString();
        applyAskPreferences(sessionKey, body);
        log.info("conversation message session={} triggerBy={} msgLen={}",
                sessionKey, triggerBy, message != null ? message.length() : 0);
        AgentRequest request = AgentRequest.builder()
                .sessionId(sessionKey)
                .userMessage(message)
                .triggerBy(triggerBy)
                .principalId(body != null && body.get("principalId") != null
                        ? body.get("principalId").toString() : triggerBy)
                .build();
        return R.ok(orchestratorService.dispatch(request));
    }

    @GetMapping(value = "/sessions/{sessionKey}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable String sessionKey,
                             @RequestParam String message,
                             @RequestParam(defaultValue = "ui") String triggerBy,
                             @RequestParam(defaultValue = "false") boolean autoCreateWarehouse) {
        SseEmitter emitter = new SseEmitter(600_000L);
        ProjectContext project = ProjectContextHolder.get();
        UserContext user = UserContextHolder.get();
        ProjectAuthContext auth = ProjectAuthContextHolder.get();
        try {
            conversationSseExecutor.execute(() -> {
                restoreStreamContext(project, user, auth);
                try {
                    sessionService.mergeSlots(sessionKey, autonomyPatchForAutoWarehouse(autoCreateWarehouse));
                    AgentRequest request = AgentRequest.builder()
                            .sessionId(sessionKey)
                            .userMessage(message)
                            .triggerBy(triggerBy)
                            .build();
                    boolean graphStream = analyticsProperties.isAskWorkflowGraphEnabled()
                            && analyticsProperties.isAskWorkflowGraphStream();
                    AgentResponse response;
                    if (graphStream) {
                        response = AskWorkflowGraphProgressHolder.run(
                                node -> {
                                    try {
                                        sendGraphNode(emitter, node);
                                    } catch (IOException e) {
                                        throw new UncheckedIOException(e);
                                    }
                                },
                                () -> orchestratorService.dispatch(request));
                    } else {
                        response = orchestratorService.dispatch(request);
                    }
                    emitter.send(SseEmitter.event().name("message").data(response.getReplyText()));
                    if (response.getEvents() != null) {
                        for (var ev : response.getEvents()) {
                            if (graphStream && "graph_node".equals(ev.getType())) {
                                continue;
                            }
                            emitter.send(SseEmitter.event().name(ev.getType()).data(objectMapper.writeValueAsString(ev.getPayload())));
                        }
                    }
                    emitter.complete();
                } catch (IOException e) {
                    emitter.completeWithError(e);
                } catch (UncheckedIOException e) {
                    emitter.completeWithError(e.getCause() != null ? e.getCause() : e);
                } catch (RuntimeException e) {
                    emitter.completeWithError(e);
                } finally {
                    UserContextHolder.clear();
                    ProjectAuthContextHolder.clear();
                    ProjectContextHolder.clear();
                }
            });
        } catch (RejectedExecutionException ex) {
            emitter.completeWithError(ex);
        }
        return emitter;
    }

    private static void restoreStreamContext(ProjectContext project, UserContext user, ProjectAuthContext auth) {
        if (project != null) {
            ProjectContextHolder.set(project);
        }
        if (user != null) {
            UserContextHolder.set(user);
        }
        if (auth != null) {
            ProjectAuthContextHolder.set(auth);
        }
    }

    private void sendGraphNode(SseEmitter emitter, AskGraphStreamEvent node) throws IOException {
        emitter.send(SseEmitter.event().name("graph_node").data(objectMapper.writeValueAsString(Map.of(
                "nodeId", node.nodeId(),
                "phase", node.phase(),
                "clarify", node.clarify(),
                "durationMs", node.durationMs()
        ))));
    }
}