package com.wisedata.harness.facade;

import com.wisedata.common.enums.AgentType;
import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
@Builder
public class AgentResponse {
    private String replyText;
    private AgentType agentUsed;
    private AgentType handoffAgent;
    private Map<String, Object> uiHints;
    private List<Map<String, Object>> artifactRefs;
    private List<PlatformJobRef> platformJobRefs;
    private List<ConversationEvent> events;
}