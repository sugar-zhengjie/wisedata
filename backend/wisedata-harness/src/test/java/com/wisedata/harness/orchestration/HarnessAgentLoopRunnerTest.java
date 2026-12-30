package com.wisedata.harness.orchestration;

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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HarnessAgentLoopRunnerTest {

    @Mock
    HarnessProperties harnessProperties;
    @Mock
    HarnessAgentChainService chainService;
    @Mock
    HarnessWorkflowCoordinator workflowCoordinator;
    @Mock
    HarnessSessionService sessionService;
    @Mock
    WorkflowTraceService workflowTraceService;
    @Mock
    FlywheelEventRecorder flywheelEventRecorder;
    @Mock
    AgentFacade analyticsFacade;

    @Test
    void waitsOnJobWhenPlatformJobPresent() {
        when(harnessProperties.isLoopEnabled()).thenReturn(true);
        when(harnessProperties.getLoopMaxDepth()).thenReturn(8);
        when(chainService.maybeChainAfter(any(), any())).thenAnswer(inv -> inv.getArgument(1));
        when(sessionService.getSlots(any())).thenReturn(Map.of());
        HarnessAgentLoopRunner runner = new HarnessAgentLoopRunner(
                List.of(analyticsFacade), harnessProperties, chainService,
                workflowCoordinator, sessionService, workflowTraceService, flywheelEventRecorder);
        AgentResponse primary = AgentResponse.builder()
                .replyText("ingest")
                .agentUsed(AgentType.CATALOG)
                .platformJobRefs(List.of())
                .loopDirective(AgentLoopDirective.builder()
                        .mode(LoopMode.WAIT_JOB)
                        .waitEventType(HarnessWorkflowCoordinator.WAIT_EVENT_INGEST_COMPLETED)
                        .nextAgent(AgentType.ANALYTICS)
                        .build())
                .build();
        AgentResponse out = runner.runUntilBlocked(
                AgentRequest.builder().sessionId("s1").userMessage("问数").build(), primary);
        assertThat(out.getEvents()).anyMatch(e -> "loop_waiting".equals(e.getType()));
    }

    @Test
    void stopsWhenStepSignatureRepeats() {
        when(harnessProperties.isLoopEnabled()).thenReturn(true);
        when(harnessProperties.getLoopMaxDepth()).thenReturn(8);
        when(harnessProperties.getLoopMaxSameStepStreak()).thenReturn(1);
        when(chainService.maybeChainAfter(any(), any())).thenAnswer(inv -> inv.getArgument(1));
        when(sessionService.getSlots(any())).thenReturn(Map.of());
        when(analyticsFacade.handle(any())).thenAnswer(inv -> AgentResponse.builder()
                .replyText("again")
                .agentUsed(AgentType.ANALYTICS)
                .handoffAgent(AgentType.ANALYTICS)
                .events(List.of(ConversationEvent.builder().type("ping").payload(Map.of()).build()))
                .build());
        HarnessAgentLoopRunner runner = new HarnessAgentLoopRunner(
                List.of(analyticsFacade), harnessProperties, chainService,
                workflowCoordinator, sessionService, workflowTraceService, flywheelEventRecorder);
        AgentResponse primary = AgentResponse.builder()
                .replyText("start")
                .agentUsed(AgentType.ANALYTICS)
                .handoffAgent(AgentType.ANALYTICS)
                .events(List.of(ConversationEvent.builder().type("ping").payload(Map.of()).build()))
                .build();
        AgentResponse out = runner.runUntilBlocked(
                AgentRequest.builder().sessionId("s2").userMessage("问").build(), primary);
        assertThat(out.getEvents()).anyMatch(e -> "loop_stuck".equals(e.getType()));
        verify(analyticsFacade, times(1)).handle(any());
    }
}