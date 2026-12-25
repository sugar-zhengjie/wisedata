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
    private final AnalyticsDslGoldenRunner analyticsDslGoldenRunner;
    private final HarnessDispatchPipeline dispatchPipeline;

    public Map<String, Object> run() {
        Map<String, Object> reply = semanticFidelityService.runAllGolden((agentType, prompt) -> {
            AgentResponse r = dispatchPipeline.dispatch(AgentRequest.builder()
                    .sessionId("golden-eval")
                    .userMessage(prompt)
                    .hintedAgent(com.wisedata.common.enums.AgentType.from(agentType))
                    .triggerBy("eval")
                    .principalId("eval")
                    .build());
            return r.getReplyText();
        });
        Map<String, Object> dsl = analyticsDslGoldenRunner.run();
        int total = ((Number) reply.getOrDefault("total", 0)).intValue()
                + ((Number) dsl.getOrDefault("total", 0)).intValue();
        int passed = ((Number) reply.getOrDefault("passed", 0)).intValue()
                + ((Number) dsl.getOrDefault("passed", 0)).intValue();
        reply.put("dslEval", dsl);
        reply.put("total", total);
        reply.put("passed", passed);
        reply.put("passRate", total == 0 ? 1.0 : (double) passed / total);
        return reply;
    }
}