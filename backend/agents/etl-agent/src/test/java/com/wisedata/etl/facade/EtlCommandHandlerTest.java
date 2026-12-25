package com.wisedata.etl.facade;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.agent.AgentCommand;
import com.wisedata.common.agent.AgentCommandTypes;
import com.wisedata.common.enums.AgentType;
import com.wisedata.core.analytics.FlywheelEventRecorder;
import com.wisedata.core.entity.EtlFlow;
import com.wisedata.core.project.PlatformProjectService;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.etl.flow.EtlFlowGraphMaterializer;
import com.wisedata.etl.flow.FlowService;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.session.HarnessSessionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EtlCommandHandlerTest {

    @Mock
    FlowService flowService;
    @Mock
    EtlFlowGraphMaterializer etlFlowGraphMaterializer;
    @Mock
    HarnessSessionService sessionService;
    @Mock
    PlatformProjectService platformProjectService;
    @Mock
    FlywheelEventRecorder flywheelEventRecorder;
    @Spy
    ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    EtlCommandHandler handler;

    @Test
    void materializeDraftCommandCreatesFlow() {
        WarehouseBuildPlan plan = WarehouseBuildPlan.builder().action("FULL").confidence(0.9).build();
        AgentCommand cmd = AgentCommand.builder()
                .targetAgent(AgentType.ETL)
                .commandType(AgentCommandTypes.ETL_MATERIALIZE_DRAFT)
                .payload(Map.of("plan", plan, "question", "test"))
                .build();
        EtlFlow flow = new EtlFlow();
        flow.setId(42L);
        flow.setStatus("DRAFT");
        when(etlFlowGraphMaterializer.saveWarehouseDraft(any(), anyString(), anyString(), anyString(), any(), any()))
                .thenReturn(flow);

        Optional<AgentResponse> out = handler.tryHandle(AgentRequest.builder()
                .sessionId("s1")
                .commands(List.of(cmd))
                .build());
        assertThat(out).isPresent();
        assertThat(out.get().getEvents()).anyMatch(e -> "etl_draft_created".equals(e.getType()));
    }
}