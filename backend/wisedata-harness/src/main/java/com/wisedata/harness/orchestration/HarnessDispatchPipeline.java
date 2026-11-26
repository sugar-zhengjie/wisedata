package com.wisedata.harness.orchestration;

import com.wisedata.common.enums.AgentType;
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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import org.springframework.beans.factory.ObjectProvider;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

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

    public AgentResponse dispatch(AgentRequest request) {
        long t0 = System.currentTimeMillis();
        GuardrailResult in = inputGuardrail.checkInput(request.getSessionId(), request.getUserMessage());
        if (!in.isAllowed()) {
            return blockedResponse(in.getMessage());
        }

        String principal = oboService.resolvePrincipal(request.getSessionId(),
                request.getPrincipalId() != null ? request.getPrincipalId() : request.getTriggerBy());
        request.setPrincipalId(principal);

        Map<String, Object> slots = contextManager.buildFullContext(request.getSessionId(), principal);
        RoutedIntent routed = intentRouter.route(request, slots);
        GuardrailResult intentCheck = intentValidator.validate(routed, request.getUserMessage());
        if (!intentCheck.isAllowed()) {
            return blockedResponse(intentCheck.getMessage());
        }

        TripleFactorResult triple = tripleFactorGateService.evaluate(
                request.getSessionId(), principal, request.getUserMessage(), routed);
        if (!triple.isAllowed()) {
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
            WarehouseAskBridge bridge = warehouseAskBridge.getIfAvailable();
            if (bridge != null && bridge.supports(request.getUserMessage())) {
                var bridged = bridge.handle(request);
                if (bridged.isPresent()) {
                    response = bridged.get();
                    if (response.getReplyText() != null) {
                        response.setReplyText(outputGuardrail.sanitizeOutput(request.getSessionId(), response.getReplyText()));
                    }
                    evalRecorder.completeRun(runId, response, System.currentTimeMillis() - t0, "PASS", true, null);
                    tokenUsageRecorder.persist(runId, request.getSessionId(), principal);
                    return response;
                }
            }
            if (routed.isMixed()) {
                response = mixedPlanExecutor.execute(request, slots, routed);
            } else {
                AnalyticsDispatchPlanner planner = analyticsDispatchPlanner.getIfAvailable();
                if (planner != null && planner.appliesTo(routed)) {
                    var planned = planner.beforeAnalytics(request, routed);
                    if (planned.isPresent()) {
                        response = planned.get();
                    } else {
                        response = dispatchSingleAgent(request, routed);
                    }
                } else {
                    response = dispatchSingleAgent(request, routed);
                }
            }
            if (response.getReplyText() != null) {
                response.setReplyText(outputGuardrail.sanitizeOutput(request.getSessionId(), response.getReplyText()));
            }
            memoryService.remember(principal, MemoryService.PREF_LAST_AGENT,
                    response.getAgentUsed() != null ? response.getAgentUsed().name() : "", request.getSessionId());
            evalRecorder.completeRun(runId, response, System.currentTimeMillis() - t0, "PASS", true, null);
            tokenUsageRecorder.persist(runId, request.getSessionId(), principal);
            return response;
        } catch (Exception e) {
            evalRecorder.completeRun(runId, null, System.currentTimeMillis() - t0, "PASS", false, e.getMessage());
            throw e;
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
        AgentResponse response = facade.handle(request);
        if (response.getAgentUsed() == null) {
            response.setAgentUsed(routed.getAgentType());
        }
        return response;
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
        if (!plannerResume) {
            sessionService.appendMessage(request.getSessionId(), "user", request.getUserMessage(), null, null);
        }
        try {
            String eventsJson = response.getEvents() != null ? mapper.writeValueAsString(response.getEvents()) : null;
            sessionService.appendMessage(request.getSessionId(), "assistant", response.getReplyText(),
                    response.getAgentUsed() != null ? response.getAgentUsed().name() : null, eventsJson);
        } catch (Exception ignored) {
        }
    }
}