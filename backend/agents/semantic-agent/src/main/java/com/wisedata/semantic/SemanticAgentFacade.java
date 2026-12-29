package com.wisedata.semantic;

import com.wisedata.common.agent.AgentCommand;
import com.wisedata.common.agent.AgentCommandTypes;
import com.wisedata.common.enums.AgentType;
import com.wisedata.core.semantic.SemanticService;
import com.wisedata.harness.facade.AgentFacade;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.llm.AgentLlmSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
@RequiredArgsConstructor
public class SemanticAgentFacade implements AgentFacade {

    private final SemanticService semanticService;
    private final AgentLlmSupport agentLlmSupport;

    @Override
    public AgentType agentType() {
        return AgentType.SEMANTIC;
    }

    @Override
    public AgentResponse handle(AgentRequest request) {
        int draftCount = semanticService.listMetrics("DRAFT").size();
        int published = semanticService.listPublishedMetrics().size();
        String rule = "语义层：草案指标 " + draftCount + " 个，已发布 " + published + " 个。"
                + " 支持 API：/api/semantic/metrics/{code}/logic、/api/semantic/metrics/query（dryRun）、"
                + "/api/semantic/attribution/metrics、/api/semantic/model/validate。";
        String llm = agentLlmSupport.tryLlmReply(request, "语义指标");
        String reply = llm != null && !llm.isBlank() ? llm + "\n\n" + rule : rule;
        return AgentResponse.builder()
                .replyText(reply)
                .agentUsed(AgentType.SEMANTIC)
                .uiHints(Map.of("link", "/semantic/metrics"))
                .build();
    }
}