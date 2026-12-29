package com.wisedata.harness.orchestration;

import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Documents Harness-facing contracts for Ask Graph migration (events/commands shape unchanged).
 */
class AskWorkflowHarnessContractTest {

    @Test
    void agentResponse_carriesChartAndWarehouseEventTypes() {
        AgentResponse sample = AgentResponse.builder()
                .replyText("ok")
                .events(List.of(
                        ConversationEvent.builder().type("chart_spec").payload(Map.of("chart", Map.of())).build(),
                        ConversationEvent.builder().type("warehouse_etl").payload(Map.of("commands", List.of())).build(),
                        ConversationEvent.builder().type("graph_node").payload(Map.of("nodeId", "plan")).build()
                ))
                .build();
        assertNotNull(sample.getEvents());
        assertFalse(sample.getEvents().stream().filter(e -> "chart_spec".equals(e.getType())).toList().isEmpty());
        assertFalse(sample.getEvents().stream().filter(e -> "warehouse_etl".equals(e.getType())).toList().isEmpty());
    }
}