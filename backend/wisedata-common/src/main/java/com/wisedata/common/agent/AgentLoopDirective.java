package com.wisedata.common.agent;

import com.wisedata.common.enums.AgentType;
import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class AgentLoopDirective {
    LoopMode mode;
    AgentType nextAgent;
    /** 如 ingest.completed、etl.flow.completed、gov.approval.decided */
    String waitEventType;
    @Builder.Default
    int maxDepthOverride = 0;
}