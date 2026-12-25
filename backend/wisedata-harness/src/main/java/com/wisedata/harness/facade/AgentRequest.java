package com.wisedata.harness.facade;

import com.wisedata.common.agent.AgentCommand;
import com.wisedata.common.enums.AgentType;
import lombok.Builder;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Data
@Builder(toBuilder = true)
public class AgentRequest {
    private String sessionId;
    private String userMessage;
    private AgentType hintedAgent;
    private Map<String, Object> constraints;
    private List<String> attachments;
    private String triggerBy;
    /** OBO: 代理执行所代表的用户/主体 */
    private String principalId;
    private Map<String, Object> knowledgePack;
  /** Harness 编排下发给目标 Agent 的结构化命令（非自然语言）。 */
    @Builder.Default
    private List<AgentCommand> commands = new ArrayList<>();
}