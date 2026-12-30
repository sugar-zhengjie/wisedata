package com.wisedata.analytics.graph;

import com.wisedata.common.agent.AgentCommand;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentRequestSnapshot;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Data
public class AskWorkflowHarnessContext {

    private final AgentRequestSnapshot requestSnapshot;
    private AgentResponse agentResponse;
    private String replyText;
    @Data
    public static class ChartDraft {
        private Map<String, Object> chartPayload;
    }

    private final ChartDraft chartDraft = new ChartDraft();
    private final List<ConversationEvent> events = new ArrayList<>();
    private final List<AgentCommand> commands = new ArrayList<>();
    private boolean ephemeralAsk;

    public AskWorkflowHarnessContext(AgentRequest agentRequest) {
        this.requestSnapshot = AgentRequestSnapshot.from(agentRequest);
    }

    public AskWorkflowHarnessContext(AgentRequestSnapshot requestSnapshot) {
        this.requestSnapshot = requestSnapshot;
    }

    public AgentRequest getAgentRequest() {
        return requestSnapshot == null ? AgentRequest.builder().build() : requestSnapshot.toAgentRequest();
    }
}