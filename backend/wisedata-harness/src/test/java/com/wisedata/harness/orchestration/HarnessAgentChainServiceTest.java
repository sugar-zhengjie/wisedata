package com.wisedata.harness.orchestration;

import com.wisedata.common.agent.AgentCommand;
import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.agent.AgentCommandTypes;
import com.wisedata.common.enums.AgentType;
import com.wisedata.core.analytics.FlywheelEventRecorder;
import com.wisedata.core.config.HarnessProperties;
import com.wisedata.core.project.PlatformProjectService;
import com.wisedata.harness.facade.AgentFacade;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.autonomy.HarnessAutonomyPolicy;
import com.wisedata.harness.session.HarnessSessionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HarnessAgentChainServiceTest {

    @Mock
    AgentFacade etlFacade;
    @Mock
    HarnessProperties harnessProperties;
    @Mock
    HarnessWorkflowCoordinator workflowCoordinator;
    @Mock
    HarnessSessionService sessionService;
    @Mock
    PlatformProjectService platformProjectService;
    @Mock
    FlywheelEventRecorder flywheelEventRecorder;
    @Mock
    HarnessAutonomyPolicy harnessAutonomyPolicy;

    @Test
    void chainsEtlWhenAutoCreateWarehouseAndCommandPresent() {
        when(harnessProperties.isAgentChainEnabled()).thenReturn(true);
        when(etlFacade.agentType()).thenReturn(AgentType.ETL);
        when(harnessAutonomyPolicy.allowsEtlJobRun(org.mockito.ArgumentMatchers.<Map<String, Object>>any()))
                .thenReturn(false);
        HarnessAgentChainService wired = new HarnessAgentChainService(
                List.of(etlFacade), harnessProperties, workflowCoordinator, sessionService, platformProjectService,
                flywheelEventRecorder, harnessAutonomyPolicy);
        when(sessionService.getSlots("s1")).thenReturn(Map.of("askAutoCreateWarehouse", true));
        AgentCommand cmd = AgentCommand.builder()
                .targetAgent(AgentType.ETL)
                .commandType(AgentCommandTypes.ETL_MATERIALIZE_DRAFT)
                .payload(Map.of("question", "q"))
                .build();
        AgentResponse primary = AgentResponse.builder()
                .replyText("chart ok")
                .agentUsed(AgentType.ANALYTICS)
                .commands(List.of(cmd))
                .build();
        when(etlFacade.handle(any())).thenReturn(AgentResponse.builder()
                        .events(List.of(ConversationEvent.builder()
                                .type("etl_draft_created")
                                .payload(Map.of("flowId", 7L))
                                .build()))
                        .agentUsed(AgentType.ETL)
                        .build())
                .thenReturn(AgentResponse.builder()
                        .events(List.of(ConversationEvent.builder()
                                .type("etl_submitted")
                                .payload(Map.of("flowId", 7L, "status", "PENDING", "autoApproved", false))
                                .build()))
                        .agentUsed(AgentType.ETL)
                        .build());
        when(platformProjectService.isEtlAutoApprove(any())).thenReturn(false);
        ProjectContextHolder.set(new ProjectContext(1L, "p1"));
        try {
        AgentRequest req = AgentRequest.builder().sessionId("s1").userMessage("x").build();
        AgentResponse out = wired.maybeChainAfter(req, primary);
        assertThat(out.getEvents()).anyMatch(e -> "etl_draft_created".equals(e.getType()));
        assertThat(out.getEvents()).anyMatch(e -> "etl_submitted".equals(e.getType()));
        verify(etlFacade, org.mockito.Mockito.times(2)).handle(any());
        } finally {
            ProjectContextHolder.clear();
        }
    }

    @Test
    void skipsChainWhenDisabled() {
        when(harnessProperties.isAgentChainEnabled()).thenReturn(false);
        HarnessAgentChainService wired = new HarnessAgentChainService(
                List.of(etlFacade), harnessProperties, workflowCoordinator, sessionService, platformProjectService,
                flywheelEventRecorder, harnessAutonomyPolicy);
        AgentResponse primary = AgentResponse.builder().commands(List.of()).build();
        AgentResponse out = wired.maybeChainAfter(AgentRequest.builder().sessionId("s1").build(), primary);
        assertThat(out).isSameAs(primary);
        verify(etlFacade, never()).handle(any());
    }
}