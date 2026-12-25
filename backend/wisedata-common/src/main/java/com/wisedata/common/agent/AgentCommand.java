package com.wisedata.common.agent;

import com.wisedata.common.enums.AgentType;
import lombok.Builder;
import lombok.Value;

import java.util.Map;

@Value
@Builder
public class AgentCommand {
    AgentType targetAgent;
    String commandType;
    Map<String, Object> payload;
    String correlationId;
}