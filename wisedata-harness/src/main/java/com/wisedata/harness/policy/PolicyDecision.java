package com.wisedata.harness.policy;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class PolicyDecision {
    private boolean allowed;
    private String reason;
}