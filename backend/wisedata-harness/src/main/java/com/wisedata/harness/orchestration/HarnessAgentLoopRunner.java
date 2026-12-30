package com.wisedata.harness.orchestration;

import com.wisedata.common.agent.AgentCommand;
import com.wisedata.common.agent.AgentLoopDirective;
import com.wisedata.common.agent.LoopMode;
import com.wisedata.common.enums.AgentType;
import com.wisedata.core.analytics.FlywheelEventRecorder;
import com.wisedata.core.config.HarnessProperties;
import com.wisedata.harness.facade.AgentFacade;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.workflow.WorkflowTraceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class HarnessAgentLoopRunner {

    private final List<AgentFacade> facades;
    private final HarnessProperties harnessProperties;
    private final HarnessAgentChainService harnessAgentChainService;
    private final HarnessWorkflowCoordinator workflowCoordinator;
    private final HarnessSessionService sessionService;
    private final WorkflowTraceService workflowTraceService;
    private final FlywheelEventRecorder flywheelEventRecorder;

    /**
     * 单轮用户 dispatch 返回后：先 chain，再按 directive/handoff 同步多跳，直至 WAIT_* 或 DONE。
     */
    public AgentResponse runUntilBlocked(AgentRequest originalRequest, AgentResponse primaryResponse) {
        if (primaryResponse == null) {
            return null;
        }
        String sessionId = originalRequest.getSessionId();
        ensureCorrelation(sessionId);
        AgentResponse merged = harnessAgentChainService.maybeChainAfter(originalRequest, primaryResponse);
        if (!harnessProperties.isLoopEnabled()) {
            return merged;
        }
        int maxDepth = harnessProperties.getLoopMaxDepth();
        int depth = readDepth(sessionId);
        AgentRequest rollingRequest = originalRequest;
        AgentResponse current = merged;
        String lastStepSignature = null;
        int sameStepStreak = 0;
        int maxSameStepStreak = Math.max(0, harnessProperties.getLoopMaxSameStepStreak());
        while (depth < maxDepth) {
            AgentLoopDirective directive = resolveDirective(current);
            if (directive == null || directive.getMode() == LoopMode.DONE) {
                clearLoopPhase(sessionId);
                break;
            }
            if (directive.getMode() == LoopMode.WAIT_USER
                    || directive.getMode() == LoopMode.WAIT_EVENT
                    || directive.getMode() == LoopMode.WAIT_JOB) {
                persistWait(sessionId, directive, current, rollingRequest);
                current = appendLoopEvent(current, "loop_waiting", Map.of(
                        "mode", directive.getMode().name(),
                        "waitEventType", directive.getWaitEventType() == null ? "" : directive.getWaitEventType()));
                flywheelEventRecorder.recordLoop(sessionId, directive.getMode().name(),
                        directive.getWaitEventType(), "loop_waiting");
                break;
            }
            if (directive.getMode() != LoopMode.CONTINUE || directive.getNextAgent() == null) {
                break;
            }
            if (maxSameStepStreak > 0) {
                String stepSig = HarnessAgentLoopSignature.stepSignature(directive, current);
                if (!stepSig.isEmpty() && stepSig.equals(lastStepSignature)) {
                    sameStepStreak++;
                } else {
                    sameStepStreak = 0;
                    lastStepSignature = stepSig;
                }
                if (sameStepStreak >= maxSameStepStreak) {
                    current = appendLoopEvent(current, "loop_stuck", Map.of(
                            "userHint", "检测到编排步骤连续重复、无进展，已自动停止。请拆分问题或调整自动入仓/摄取选项后重试。",
                            "stepSignature", stepSig));
                    flywheelEventRecorder.recordLoop(sessionId, "stuck", null, "signature=" + stepSig);
                    log.warn("agent loop stuck session={} signature={}", sessionId, stepSig);
                    break;
                }
            }
            String loopSpan = workflowTraceService.openSpan(sessionId, "agent_loop_step",
                    "Loop → " + directive.getNextAgent().name(), null,
                    Map.of("depth", depth + 1, "agent", directive.getNextAgent().name()));
            AgentRequest nextReq = rollingRequest.toBuilder()
                    .hintedAgent(directive.getNextAgent())
                    .userMessage(resolveNextMessage(rollingRequest, current, directive.getNextAgent()))
                    .build();
            AgentResponse step = dispatchFacade(nextReq);
            workflowCoordinator.onPrimaryAgentResponse(sessionId, step);
            step = harnessAgentChainService.maybeChainAfter(nextReq, step);
            current = mergeResponses(current, step);
            rollingRequest = nextReq;
            depth++;
            sessionService.mergeSlots(sessionId, Map.of(AgentLoopSlots.LOOP_DEPTH, depth));
            workflowTraceService.closeSpan(sessionId, loopSpan, "success", "step done",
                    Map.of("agent", directive.getNextAgent().name()));
        }
        if (depth >= maxDepth) {
            current = appendLoopEvent(current, "loop_exhausted", Map.of(
                    "maxDepth", maxDepth,
                    "userHint", "智能体循环已达上限（" + maxDepth + " 步）。请拆分问题、关闭自动入仓后重试，或联系管理员。"));
            flywheelEventRecorder.recordLoop(sessionId, "exhausted", null, "maxDepth=" + maxDepth);
            log.warn("agent loop exhausted session={} depth={}", sessionId, depth);
        }
        return current;
    }

    /** 异步事件（摄取完成等）唤醒 loop。 */
    public boolean tryWakeForEvent(String sessionId, String eventType, String defaultQuestion) {
        if (!StringUtils.hasText(sessionId)) {
            return false;
        }
        Map<String, Object> slots = sessionService.getSlots(sessionId);
        String wait = stringVal(slots.get(AgentLoopSlots.LOOP_WAIT_EVENT_TYPE));
        if (!eventType.equals(wait)) {
            return false;
        }
        Object resumeAgent = slots.get(AgentLoopSlots.LOOP_RESUME_AGENT);
        AgentType agent = resumeAgent != null
                ? AgentType.from(resumeAgent.toString())
                : AgentType.ANALYTICS;
        String question = stringVal(slots.get(AgentLoopSlots.LOOP_PENDING_QUESTION));
        if (!StringUtils.hasText(question)) {
            question = defaultQuestion;
        }
        clearWait(sessionId);
        sessionService.mergeSlots(sessionId, Map.of(AgentLoopSlots.LOOP_PHASE, "RUNNING"));
        return true;
    }

    public AgentRequest buildWakeRequest(String sessionId, AgentType agent, String message) {
        Map<String, Object> constraints = new LinkedHashMap<>();
        constraints.put("loopWake", true);
        return AgentRequest.builder()
                .sessionId(sessionId)
                .userMessage(message == null ? "" : message)
                .hintedAgent(agent)
                .triggerBy("loop-wake")
                .constraints(constraints)
                .build();
    }

    private AgentLoopDirective resolveDirective(AgentResponse response) {
        if (response.getLoopDirective() != null) {
            return response.getLoopDirective();
        }
        if (response.getHandoffAgent() != null) {
            return AgentLoopDirective.builder()
                    .mode(LoopMode.CONTINUE)
                    .nextAgent(response.getHandoffAgent())
                    .build();
        }
        if (hasWarehouseEtlCommand(response)) {
            return null;
        }
        if (response.getPlatformJobRefs() != null && !response.getPlatformJobRefs().isEmpty()) {
            return AgentLoopDirective.builder()
                    .mode(LoopMode.WAIT_JOB)
                    .waitEventType(HarnessWorkflowCoordinator.WAIT_EVENT_INGEST_COMPLETED)
                    .nextAgent(AgentType.ANALYTICS)
                    .build();
        }
        List<AgentCommand> cmds = response.getCommands();
        if (cmds != null) {
            for (AgentCommand c : cmds) {
                if (c.getTargetAgent() == AgentType.GOVERNANCE) {
                    return AgentLoopDirective.builder()
                            .mode(LoopMode.WAIT_USER)
                            .waitEventType(HarnessWorkflowCoordinator.WAIT_EVENT_GOV_APPROVAL)
                            .nextAgent(AgentType.SEMANTIC)
                            .build();
                }
            }
        }
        if (response.getEvents() != null) {
            for (ConversationEvent e : response.getEvents()) {
                if ("gov_metric_submitted".equals(e.getType())) {
                    return AgentLoopDirective.builder()
                            .mode(LoopMode.WAIT_USER)
                            .waitEventType(HarnessWorkflowCoordinator.WAIT_EVENT_GOV_APPROVAL)
                            .nextAgent(AgentType.SEMANTIC)
                            .build();
                }
            }
        }
        return AgentLoopDirective.builder().mode(LoopMode.DONE).build();
    }

    private static boolean hasWarehouseEtlCommand(AgentResponse response) {
        if (response.getCommands() != null && !response.getCommands().isEmpty()) {
            return true;
        }
        if (response.getEvents() == null) {
            return false;
        }
        return response.getEvents().stream().anyMatch(e -> "warehouse_etl_command".equals(e.getType()));
    }

    private void persistWait(String sessionId, AgentLoopDirective directive, AgentResponse response,
                             AgentRequest request) {
        Map<String, Object> patch = new LinkedHashMap<>();
        patch.put(AgentLoopSlots.LOOP_PHASE, directive.getMode().name());
        if (directive.getWaitEventType() != null) {
            patch.put(AgentLoopSlots.LOOP_WAIT_EVENT_TYPE, directive.getWaitEventType());
        }
        if (directive.getNextAgent() != null) {
            patch.put(AgentLoopSlots.LOOP_RESUME_AGENT, directive.getNextAgent().name());
        }
        if (StringUtils.hasText(request.getUserMessage())) {
            patch.put(AgentLoopSlots.LOOP_PENDING_QUESTION, request.getUserMessage());
            patch.put("plannerPendingQuestion", request.getUserMessage());
        }
        if (response.getPlatformJobRefs() != null && !response.getPlatformJobRefs().isEmpty()) {
            patch.put(AgentLoopSlots.LOOP_PENDING_JOB_ID,
                    response.getPlatformJobRefs().getFirst().getPlatformJobId());
        }
        sessionService.mergeSlots(sessionId, patch);
    }

    private void ensureCorrelation(String sessionId) {
        if (!StringUtils.hasText(sessionId)) {
            return;
        }
        Map<String, Object> slots = sessionService.getSlots(sessionId);
        if (slots.get(AgentLoopSlots.LOOP_CORRELATION_ID) == null) {
            sessionService.mergeSlots(sessionId, Map.of(
                    AgentLoopSlots.LOOP_CORRELATION_ID, UUID.randomUUID().toString(),
                    AgentLoopSlots.LOOP_DEPTH, 0));
        }
    }

    private int readDepth(String sessionId) {
        if (!StringUtils.hasText(sessionId)) {
            return 0;
        }
        Object d = sessionService.getSlots(sessionId).get(AgentLoopSlots.LOOP_DEPTH);
        if (d instanceof Number n) {
            return n.intValue();
        }
        return 0;
    }

    private void clearLoopPhase(String sessionId) {
        if (StringUtils.hasText(sessionId)) {
            sessionService.mergeSlots(sessionId, Map.of(AgentLoopSlots.LOOP_PHASE, "DONE"));
        }
    }

    private void clearWait(String sessionId) {
        sessionService.mergeSlots(sessionId, Map.of(
                AgentLoopSlots.LOOP_PHASE, "RUNNING",
                AgentLoopSlots.LOOP_WAIT_EVENT_TYPE, ""));
    }

    private AgentResponse dispatchFacade(AgentRequest request) {
        AgentFacade facade = facadeMap().get(request.getHintedAgent());
        if (facade == null) {
            return AgentResponse.builder()
                    .replyText("No agent for " + request.getHintedAgent())
                    .agentUsed(AgentType.ORCHESTRATOR)
                    .build();
        }
        AgentResponse response = facade.handle(request);
        if (response.getAgentUsed() == null) {
            response.setAgentUsed(request.getHintedAgent());
        }
        return response;
    }

    private static String resolveNextMessage(AgentRequest rolling, AgentResponse current, AgentType next) {
        if (next == AgentType.ANALYTICS && StringUtils.hasText(rolling.getUserMessage())) {
            return rolling.getUserMessage();
        }
        return rolling.getUserMessage() == null ? "" : rolling.getUserMessage();
    }

    private static AgentResponse mergeResponses(AgentResponse base, AgentResponse extra) {
        if (extra == null) {
            return base;
        }
        List<ConversationEvent> events = new ArrayList<>();
        if (base.getEvents() != null) {
            events.addAll(base.getEvents());
        }
        if (extra.getEvents() != null) {
            events.addAll(extra.getEvents());
        }
        String reply = base.getReplyText();
        if (StringUtils.hasText(extra.getReplyText())) {
            reply = (reply == null ? "" : reply + "\n\n") + extra.getReplyText();
        }
        return AgentResponse.builder()
                .replyText(reply)
                .agentUsed(extra.getAgentUsed() != null ? extra.getAgentUsed() : base.getAgentUsed())
                .events(events)
                .uiHints(extra.getUiHints() != null ? extra.getUiHints() : base.getUiHints())
                .commands(extra.getCommands() != null && !extra.getCommands().isEmpty()
                        ? extra.getCommands() : base.getCommands())
                .platformJobRefs(extra.getPlatformJobRefs() != null
                        ? extra.getPlatformJobRefs() : base.getPlatformJobRefs())
                .loopDirective(extra.getLoopDirective() != null ? extra.getLoopDirective() : base.getLoopDirective())
                .handoffAgent(extra.getHandoffAgent() != null ? extra.getHandoffAgent() : base.getHandoffAgent())
                .build();
    }

    private static AgentResponse appendLoopEvent(AgentResponse base, String type, Map<String, Object> payload) {
        List<ConversationEvent> events = new ArrayList<>();
        if (base.getEvents() != null) {
            events.addAll(base.getEvents());
        }
        events.add(ConversationEvent.builder().type(type).payload(payload).build());
        base.setEvents(events);
        return base;
    }

    private Map<AgentType, AgentFacade> facadeMap() {
        return facades.stream().collect(Collectors.toMap(AgentFacade::agentType, Function.identity(), (a, b) -> a));
    }

    private static String stringVal(Object o) {
        return o == null ? null : o.toString().trim();
    }
}