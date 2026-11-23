package com.wisedata.core.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "wisedata.harness")
public class HarnessProperties {
    private boolean enabled = true;
    private int ingestPoolSize = 4;
    private int analyticsRowLimit = 500;
    private Security security = new Security();
    private Eval eval = new Eval();

    @Data
    public static class Security {
        private boolean inputGuardrailEnabled = true;
        private boolean outputGuardrailEnabled = true;
        private boolean sqlSafetyEnabled = true;
        private boolean intentValidationEnabled = true;
        private boolean oboEnforced = true;
        private int rateLimitPerMinute = 120;
        /** apiKey -> scopes (read, write, admin, etl:run, semantic:publish) */
        private java.util.Map<String, java.util.List<String>> apiKeyScopes = new java.util.HashMap<>();
        private boolean tripleFactorConfirmationEnabled = true;
        private boolean outputExfiltrationBlockEnabled = true;
    }

    @Data
    public static class Eval {
        private boolean enabled = true;
        private boolean recordTokenEstimate = true;
    }
}