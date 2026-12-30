package com.wisedata.harness.orchestration;

import com.wisedata.common.agent.AgentLoopDirective;
import com.wisedata.common.agent.LoopMode;
import com.wisedata.common.enums.AgentType;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class HarnessAgentLoopSignatureTest {

    @Test
    void signatureIncludesAgentEventsAndCommands() {
        AgentLoopDirective directive = AgentLoopDirective.builder()
                .mode(LoopMode.CONTINUE)
                .nextAgent(AgentType.ETL)
                .build();
        AgentResponse response = AgentResponse.builder()
                .events(List.of(ConversationEvent.builder().type("warehouse_etl_command").payload(Map.of()).build()))
                .build();
        String sig = HarnessAgentLoopSignature.stepSignature(directive, response);
        assertThat(sig).contains("ETL").contains("warehouse_etl_command");
    }
}