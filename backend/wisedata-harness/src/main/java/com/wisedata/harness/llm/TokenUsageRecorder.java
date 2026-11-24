package com.wisedata.harness.llm;

import com.wisedata.harness.persistence.HarnessTokenUsage;
import com.wisedata.harness.persistence.HarnessTokenUsageMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class TokenUsageRecorder {

    private final HarnessTokenUsageMapper usageMapper;

    public void persist(long agentRunId, String sessionId, String principalId) {
        TokenUsageHolder.UsageSnapshot snap = TokenUsageHolder.get();
        if (snap == null || agentRunId < 0) {
            return;
        }
        HarnessTokenUsage row = new HarnessTokenUsage();
        row.setAgentRunId(agentRunId);
        row.setSessionId(sessionId);
        row.setPrincipalId(principalId);
        row.setPromptTokens(snap.getPromptTokens());
        row.setCompletionTokens(snap.getCompletionTokens());
        row.setTotalTokens(snap.getTotalTokens());
        row.setSource(snap.getSource());
        row.setCreatedAt(LocalDateTime.now());
        usageMapper.insert(row);
        TokenUsageHolder.reset();
    }
}