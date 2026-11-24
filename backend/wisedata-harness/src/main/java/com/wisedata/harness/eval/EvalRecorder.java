package com.wisedata.harness.eval;

import com.wisedata.common.enums.AgentType;
import com.wisedata.core.config.HarnessProperties;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.persistence.HarnessAgentRun;
import com.wisedata.harness.persistence.HarnessAgentRunMapper;
import com.wisedata.harness.orchestration.RoutedIntent;
import com.wisedata.harness.llm.TokenUsageHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class EvalRecorder {

    private final HarnessProperties harnessProperties;
    private final HarnessAgentRunMapper runMapper;

    public long startRun(AgentRequest request, String principalId, RoutedIntent intent, String inputGuard) {
        if (!harnessProperties.getEval().isEnabled()) {
            return -1;
        }
        HarnessAgentRun run = new HarnessAgentRun();
        run.setSessionId(request.getSessionId());
        run.setPrincipalId(principalId);
        run.setAgentType(intent.getAgentType().name());
        run.setIntentConfidence(intent.getConfidence());
        run.setInputGuardrail(inputGuard);
        run.setSuccess(true);
        if (harnessProperties.getEval().isRecordTokenEstimate() && request.getUserMessage() != null) {
            run.setPromptTokens(estimateTokens(request.getUserMessage()));
        }
        run.setCreatedAt(LocalDateTime.now());
        runMapper.insert(run);
        return run.getId();
    }

    public void completeRun(long runId, AgentResponse response, long durationMs, String outputGuard, boolean success, String error) {
        if (runId < 0) {
            return;
        }
        HarnessAgentRun run = runMapper.selectById(runId);
        if (run == null) {
            return;
        }
        run.setDurationMs(durationMs);
        run.setOutputGuardrail(outputGuard);
        run.setSuccess(success);
        run.setErrorMsg(error);
        TokenUsageHolder.UsageSnapshot usage = TokenUsageHolder.get();
        if (usage != null) {
            run.setPromptTokens(usage.getPromptTokens());
            run.setCompletionTokens(usage.getCompletionTokens());
        } else if (response != null && response.getReplyText() != null) {
            run.setCompletionTokens(estimateTokens(response.getReplyText()));
        }
        runMapper.updateById(run);
    }

    public int estimateTokens(String text) {
        if (text == null) {
            return 0;
        }
        return Math.max(1, text.length() / 4);
    }
}