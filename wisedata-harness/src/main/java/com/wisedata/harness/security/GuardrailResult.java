package com.wisedata.harness.security;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class GuardrailResult {
    private boolean allowed;
    private String ruleId;
    private String message;
    private String severity;
}