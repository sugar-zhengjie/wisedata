package com.wisedata.harness.facade;

import com.wisedata.common.agent.AgentCommand;
import com.wisedata.common.agent.AgentLoopDirective;
import com.wisedata.common.enums.AgentType;
import lombok.Builder;
import lombok.Data;

import java.util.ArrayList;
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
    /** 建议 Harness 后续调度的下游命令（问数 → ETL 等）。 */
    @Builder.Default
    private List<AgentCommand> commands = new ArrayList<>();
    /** Harness Agent Loop 的下一步语义（优先于 handoffAgent）。 */
    private AgentLoopDirective loopDirective;
}