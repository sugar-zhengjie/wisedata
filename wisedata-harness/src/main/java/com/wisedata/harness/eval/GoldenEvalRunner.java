package com.wisedata.harness.eval;

import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.orchestration.HarnessDispatchPipeline;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
@RequiredArgsConstructor
public class GoldenEvalRunner {

    private final SemanticFidelityService semanticFidelityService;
    private final HarnessDispatchPipeline dispatchPipeline;

    public Map<String, Object> run() {
        return semanticFidelityService.runAllGolden((agentType, prompt) -> {
            AgentResponse r = dispatchPipeline.dispatch(AgentRequest.builder()
                    .sessionId("golden-eval")
                    .userMessage(prompt)
                    .hintedAgent(com.wisedata.common.enums.AgentType.from(agentType))
                    .triggerBy("eval")
                    .principalId("eval")
                    .build());
            return r.getReplyText();
        });
    }
}