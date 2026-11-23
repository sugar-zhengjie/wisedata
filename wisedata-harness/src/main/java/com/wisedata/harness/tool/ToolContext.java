package com.wisedata.harness.tool;

import com.wisedata.common.enums.AgentType;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ToolContext {
    private String sessionId;
    private AgentType agentType;
    private Long agentRunId;
    private boolean readOnly;
    private Long publishedSemanticVersion;
    private String triggerBy;
    private String principalId;
    private java.util.Set<String> apiKeyScopes;
}