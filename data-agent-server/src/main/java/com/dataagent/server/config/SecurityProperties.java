package com.dataagent.server.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "data-agent.security")
public class SecurityProperties {

    /**
     * When true, all API requests must include header X-API-Key matching api-key.
     */
    private boolean apiKeyEnabled = true;

    private String apiKey = "dev-api-key-change-me";
}
