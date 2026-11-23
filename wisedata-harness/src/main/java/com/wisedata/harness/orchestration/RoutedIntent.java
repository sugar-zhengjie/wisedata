package com.wisedata.harness.orchestration;

import com.wisedata.common.enums.AgentType;
import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class RoutedIntent {
    private AgentType agentType;
    private boolean mixed;
    private double confidence;
}