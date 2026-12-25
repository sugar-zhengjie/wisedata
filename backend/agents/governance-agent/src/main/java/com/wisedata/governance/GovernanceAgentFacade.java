package com.wisedata.governance;

import com.wisedata.common.enums.AgentType;
import com.wisedata.core.governance.GovernanceService;
import com.wisedata.harness.facade.AgentFacade;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.llm.AgentLlmSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class GovernanceAgentFacade implements AgentFacade {

    private final GovernanceService governanceService;
    private final AgentLlmSupport agentLlmSupport;
    private final GovernanceCommandHandler governanceCommandHandler;

    @Override
    public AgentType agentType() {
        return AgentType.GOVERNANCE;
    }

    @Override
    public AgentResponse handle(AgentRequest request) {
        var commandHandled = governanceCommandHandler.tryHandle(request);
        if (commandHandled.isPresent()) {
            return commandHandled.get();
        }
        var validation = governanceService.validateMetrics();
        int pending = governanceService.pending().size();
        String rule = "治理：待审批 " + pending + " 条；草案校验冲突 " + validation.get("conflictCount") + " 项。";
        String llm = agentLlmSupport.tryLlmReply(request, "数据治理");
        String reply = llm != null && !llm.isBlank() ? llm + "\n\n" + rule : rule;
        return AgentResponse.builder()
                .replyText(reply)
                .agentUsed(AgentType.GOVERNANCE)
                .events(List.of(ConversationEvent.builder()
                        .type("approval_required")
                        .payload(validation)
                        .build()))
                .uiHints(Map.of("link", "/governance/approvals"))
                .build();
    }
}