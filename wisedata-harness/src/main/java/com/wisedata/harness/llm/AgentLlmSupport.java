package com.wisedata.harness.llm;

import com.wisedata.harness.facade.AgentRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AgentLlmSupport {

    private final HarnessLlmService harnessLlmService;

    public String tryLlmReply(AgentRequest request, String agentRoleChinese) {
        return harnessLlmService.completeForAgent(
                agentRoleChinese,
                request.getUserMessage(),
                request.getKnowledgePack(),
                request.getConstraints());
    }
}