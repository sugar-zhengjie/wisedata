package com.wisedata.harness.orchestration;

import com.wisedata.common.enums.AgentType;
import com.wisedata.core.analytics.AnalyticsPlanRequestCache;
import com.wisedata.core.warehouse.WarehouseLayerIntentHelper;
import com.wisedata.common.workflow.WorkflowTraceContext;
import com.wisedata.harness.ask.AskWarehousePreferences;
import com.wisedata.harness.context.ContextManagerService;
import com.wisedata.harness.conversation.ConversationContextService;
import com.wisedata.harness.eval.EvalRecorder;
import com.wisedata.harness.facade.AgentFacade;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.knowledge.HarnessKnowledgeService;
import com.wisedata.harness.llm.TokenUsageRecorder;
import com.wisedata.harness.memory.MemoryService;
import com.wisedata.harness.security.GuardrailResult;
import com.wisedata.harness.security.InputGuardrailService;
import com.wisedata.harness.security.IntentValidator;
import com.wisedata.harness.security.ApiKeyScopeHolder;
import com.wisedata.harness.security.TripleFactorGateService;
import com.wisedata.harness.security.TripleFactorResult;
import com.wisedata.harness.security.ObOService;
import com.wisedata.harness.security.OutputGuardrailService;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.workflow.WorkflowRunCoordinator;
import com.wisedata.harness.workflow.WorkflowTraceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import org.springframework.beans.factory.ObjectProvider;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class HarnessDispatchPipeline {

    private final List<AgentFacade> facades;
    private final IntentRouter intentRouter;
    private final IntentValidator intentValidator;
    private final InputGuardrailService inputGuardrail;
    private final OutputGuardrailService outputGuardrail;
    private final ObOService oboService;
    private final HarnessKnowledgeService knowledgeService;
    private final ConversationContextService conversationContextService;
    private final ContextManagerService contextManager;
    private final MemoryService memoryService;
    private final HarnessSessionService sessionService;
    private final MixedPlanExecutor mixedPlanExecutor;
    private final EvalRecorder evalRecorder;
    private final TokenUsageRecorder tokenUsageRecorder;
    private final ApiKeyScopeHolder apiKeyScopeHolder;
    private final TripleFactorGateService tripleFactorGateService;
    private final ObjectProvider<WarehouseAskBridge> warehouseAskBridge;
    private final ObjectProvider<AnalyticsDispatchPlanner> analyticsDispatchPlanner;
    private final WorkflowTraceService workflowTraceService;
    private final WorkflowRunCoordinator workflowRunCoordinator;
    private final HarnessAgentLoopRunner harnessAgentLoopRunner;
    private final HarnessWorkflowCoordinator harnessWorkflowCoordinator;
    private final AnalyticsIntentMatcher analyticsIntentMatcher;

    public AgentResponse dispatch(AgentRequest request) {
        long t0 = System.currentTimeMillis();
        WorkflowTraceContext.setSession(request.getSessionId());
        String orchestratorSpan = null;
        int userLen = request.getUserMessage() != null ? request.getUserMessage().length() : 0;
        log.info("Harness dispatch start session={} triggerBy={} userMsgLen={}",
                request.getSessionId(), request.getTriggerBy(), userLen);
        try {
        GuardrailResult in = inputGuardrail.checkInput(request.getSessionId(), request.getUserMessage());
        if (!in.isAllowed()) {
            log.warn("Harness input blocked session={} rule={} msg={}",
                    request.getSessionId(), in.getRuleId(), in.getMessage());
            return blockedResponse(in.getMessage());
        }

        String principal = oboService.resolvePrincipal(request.getSessionId(),
                request.getPrincipalId() != null ? request.getPrincipalId() : request.getTriggerBy());
        request.setPrincipalId(principal);

        String correlationId = HarnessDispatchCorrelation.ensure(sessionService, request.getSessionId());
        Map<String, Object> slots = contextManager.buildFullContext(request.getSessionId(), principal);
        RoutedIntent routed = intentRouter.route(request, slots);
        if (routed.getAgentType() != AgentType.ANALYTICS
                && analyticsIntentMatcher.looksLikeAnalytics(request.getUserMessage())
                && !analyticsIntentMatcher.looksLikeEtlSubmit(request.getUserMessage())
                && !WarehouseLayerIntentHelper.looksLikeCleaningToDwd(request.getUserMessage())) {
            routed = new RoutedIntent(AgentType.ANALYTICS, false, 0.82);
        }
        GuardrailResult intentCheck = intentValidator.validate(routed, request.getUserMessage());
        if (!intentCheck.isAllowed()) {
            log.warn("Harness intent blocked session={} agent={} msg={}",
                    request.getSessionId(), routed.getAgentType(), intentCheck.getMessage());
            return blockedResponse(intentCheck.getMessage());
        }

        log.info("Harness routed session={} agent={} mixed={} confidence={}",
                request.getSessionId(), routed.getAgentType(), routed.isMixed(), routed.getConfidence());

        TripleFactorResult triple = tripleFactorGateService.evaluate(
                request.getSessionId(), principal, request.getUserMessage(), routed);
        if (!triple.isAllowed()) {
            log.info("Harness triple-factor gate session={} confirmationId={}",
                    request.getSessionId(), triple.getConfirmationId());
            return AgentResponse.builder()
                    .replyText(triple.getMessage())
                    .agentUsed(AgentType.ORCHESTRATOR)
                    .events(triple.getEvents())
                    .uiHints(java.util.Map.of("confirmationId", triple.getConfirmationId()))
                    .build();
        }

        String lob = lineOfBusiness(routed.getAgentType());
        String ragQuery = conversationContextService.resolveRagQuery(
                request.getSessionId(), request.getUserMessage());
        request.setKnowledgePack(knowledgeService.buildKnowledgePack(
                request.getSessionId(), request.getUserMessage(), lob, ragQuery));
        Map<String, Object> constraints = new java.util.HashMap<>();
        constraints.put("fullContext", slots);
        constraints.put("apiKeyScopes", apiKeyScopeHolder.current());
        request = request.toBuilder().constraints(constraints).build();

        long runId = evalRecorder.startRun(request, principal, routed, in.getRuleId());

        AgentResponse response;
        try {
            if (routed.getAgentType() == AgentType.ANALYTICS) {
                workflowTraceService.record(request.getSessionId(), "route", "意图路由", "success",
                        routed.getAgentType().name(), null,
                        Map.of("mixed", routed.isMixed(), "confidence", routed.getConfidence()));
                workflowRunCoordinator.bindAnalyticsTurn(request, routed);
            }
            orchestratorSpan = workflowTraceService.openSpan(request.getSessionId(), "orchestrator", "编排调度",
                    null, Map.of("agent", routed.getAgentType().name(), "correlationId", correlationId));
            if (routed.isMixed()) {
                response = mixedPlanExecutor.execute(request, slots, routed);
            } else {
                AnalyticsDispatchPlanner planner = analyticsDispatchPlanner.getIfAvailable();
                java.util.Optional<AgentResponse> planned = java.util.Optional.empty();
                if (planner != null && planner.appliesTo(routed)) {
                    planned = planner.beforeAnalytics(request, routed);
                }
                if (planned.isPresent()) {
                    response = planned.get();
                } else {
                    boolean lightAnalyticsAsk = routed.getAgentType() == AgentType.ANALYTICS
                            && !AskWarehousePreferences.autoCreateWarehouse(slots);
                    WarehouseAskBridge bridge = warehouseAskBridge.getIfAvailable();
                    if (!lightAnalyticsAsk && bridge != null && bridge.supports(request.getUserMessage())) {
                        var bridged = bridge.handle(request);
                        if (bridged.isPresent()) {
                            response = bridged.get();
                        } else {
                            response = dispatchSingleAgent(request, routed);
                        }
                    } else {
                        response = dispatchSingleAgent(request, routed);
                    }
                }
            }
            if (response.getReplyText() != null) {
                response.setReplyText(outputGuardrail.sanitizeOutput(request.getSessionId(), response.getReplyText()));
            }
            harnessWorkflowCoordinator.onPrimaryAgentResponse(request.getSessionId(), response);
            response = harnessAgentLoopRunner.runUntilBlocked(request, response);
            memoryService.remember(principal, MemoryService.PREF_LAST_AGENT,
                    response.getAgentUsed() != null ? response.getAgentUsed().name() : "", request.getSessionId());
            if (orchestratorSpan != null) {
                workflowTraceService.closeSpan(request.getSessionId(), orchestratorSpan, "success", "完成",
                        Map.of("agentUsed", response.getAgentUsed() != null ? response.getAgentUsed().name() : ""));
            }
            log.info("Harness dispatch done session={} durationMs={} agent={} evalRunId={}",
                    request.getSessionId(), System.currentTimeMillis() - t0,
                    response.getAgentUsed(), runId);
            evalRecorder.completeRun(runId, response, System.currentTimeMillis() - t0, "PASS", true, null);
            tokenUsageRecorder.persist(runId, request.getSessionId(), principal);
            return response;
        } catch (Exception e) {
            log.error("Harness dispatch failed session={} durationMs={} evalRunId={}: {}",
                    request.getSessionId(), System.currentTimeMillis() - t0, runId, e.getMessage(), e);
            if (orchestratorSpan != null) {
                workflowTraceService.closeSpan(request.getSessionId(), orchestratorSpan, "failed", e.getMessage(),
                        Map.of());
            }
            evalRecorder.completeRun(runId, null, System.currentTimeMillis() - t0, "PASS", false, e.getMessage());
            throw e;
        }
        } finally {
            AnalyticsPlanRequestCache.clear();
            WorkflowTraceContext.clear();
        }
    }

    private AgentResponse dispatchSingleAgent(AgentRequest request, RoutedIntent routed) {
        AgentFacade facade = facadeMap().get(routed.getAgentType());
        if (facade == null) {
            return AgentResponse.builder()
                    .replyText("No agent available for " + routed.getAgentType())
                    .agentUsed(AgentType.ORCHESTRATOR)
                    .build();
        }
        String agentSpan = workflowTraceService.openSpan(request.getSessionId(), "agent", routed.getAgentType().name(),
                WorkflowTraceContext.currentParentId(), Map.of("agentType", routed.getAgentType().name()));
        try {
            AgentResponse response = facade.handle(request);
            if (response.getAgentUsed() == null) {
                response.setAgentUsed(routed.getAgentType());
            }
            workflowTraceService.closeSpan(request.getSessionId(), agentSpan, "success", "Agent 返回",
                    Map.of("eventCount", response.getEvents() != null ? response.getEvents().size() : 0));
            return response;
        } catch (RuntimeException e) {
            workflowTraceService.closeSpan(request.getSessionId(), agentSpan, "failed", e.getMessage(), Map.of());
            throw e;
        }
    }

    private AgentResponse blockedResponse(String msg) {
        return AgentResponse.builder()
                .replyText(msg)
                .agentUsed(AgentType.ORCHESTRATOR)
                .build();
    }

    private String lineOfBusiness(AgentType type) {
        return switch (type) {
            case ANALYTICS -> "analytics";
            case ETL, CATALOG, MULTIMODAL -> "engineering";
            case SEMANTIC, GOVERNANCE -> "governance";
            default -> "general";
        };
    }

    private Map<AgentType, AgentFacade> facadeMap() {
        return facades.stream().collect(Collectors.toMap(AgentFacade::agentType, Function.identity(), (a, b) -> a));
    }

    public void persistTurn(AgentRequest request, AgentResponse response, com.fasterxml.jackson.databind.ObjectMapper mapper) {
        boolean plannerResume = request.getConstraints() != null
                && Boolean.TRUE.equals(request.getConstraints().get("plannerResume"));
        boolean confirmAskTurn = request.getConstraints() != null
                && Boolean.TRUE.equals(request.getConstraints().get("confirmAskTurn"));
        boolean recheckAskTurn = request.getConstraints() != null
                && Boolean.TRUE.equals(request.getConstraints().get("recheckAskTurn"));
        boolean loopWake = request.getConstraints() != null
                && Boolean.TRUE.equals(request.getConstraints().get("loopWake"));
        if (!plannerResume && !confirmAskTurn && !recheckAskTurn && !loopWake) {
            sessionService.appendMessage(request.getSessionId(), "user", request.getUserMessage(), null, null);
        }
        try {
            var events = response.getEvents() != null
                    ? new java.util.ArrayList<>(response.getEvents())
                    : new java.util.ArrayList<com.wisedata.harness.facade.ConversationEvent>();
            Integer workflowTurn = workflowRunCoordinator.liveUserTurnIndex(request.getSessionId());
            if (workflowTurn != null && routedUsesWorkflow(response)) {
                java.util.Map<String, Object> bound = new java.util.LinkedHashMap<>();
                bound.put("userTurnIndex", workflowTurn);
                Object runId = sessionService.getSlots(request.getSessionId())
                        .get(com.wisedata.harness.workflow.WorkflowRunCoordinator.SLOT_WORKFLOW_RUN_ID);
                if (runId != null) {
                    bound.put("workflowRunId", runId);
                }
                events.add(com.wisedata.harness.facade.ConversationEvent.builder()
                        .type("workflow_bound")
                        .payload(bound)
                        .build());
            }
            String eventsJson = events.isEmpty() ? null : mapper.writeValueAsString(events);
            sessionService.appendMessage(request.getSessionId(), "assistant", response.getReplyText(),
                    response.getAgentUsed() != null ? response.getAgentUsed().name() : null, eventsJson);
        } catch (Exception ignored) {
        }
    }

    private static boolean routedUsesWorkflow(AgentResponse response) {
        if (response.getAgentUsed() == null) {
            return false;
        }
        if (response.getAgentUsed() == AgentType.ANALYTICS) {
            return true;
        }
        if (response.getAgentUsed() == AgentType.ETL && response.getEvents() != null) {
            return response.getEvents().stream().anyMatch(ev ->
                    "flow_draft_ready".equals(ev.getType()) || "flow_submitted".equals(ev.getType()));
        }
        return false;
    }
}