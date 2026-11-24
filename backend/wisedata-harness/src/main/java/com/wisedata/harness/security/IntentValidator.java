package com.wisedata.harness.security;

import com.wisedata.common.enums.AgentType;
import com.wisedata.core.config.HarnessProperties;
import com.wisedata.harness.orchestration.RoutedIntent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class IntentValidator {

    private final HarnessProperties harnessProperties;
    private final InputGuardrailService inputGuardrailService;

    public GuardrailResult validate(RoutedIntent intent, String userMessage) {
        if (!harnessProperties.getSecurity().isIntentValidationEnabled()) {
            return GuardrailResult.builder().allowed(true).build();
        }
        String lob = lineOfBusiness(intent.getAgentType());
        if (inputGuardrailService.containsDeniedIntent(userMessage, lob)) {
            return GuardrailResult.builder()
                    .allowed(false)
                    .ruleId("INTENT_LINE_MISMATCH")
                    .message("当前意图与危险操作不匹配，已拒绝")
                    .severity("HIGH")
                    .build();
        }
        return GuardrailResult.builder().allowed(true).ruleId("INTENT_PASS").build();
    }

    private String lineOfBusiness(AgentType type) {
        return switch (type) {
            case ANALYTICS -> "analytics";
            case ETL, CATALOG, MULTIMODAL -> "engineering";
            case SEMANTIC, GOVERNANCE -> "governance";
            default -> "general";
        };
    }
}