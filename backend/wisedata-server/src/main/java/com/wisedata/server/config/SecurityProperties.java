package com.wisedata.server.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "wisedata.security")
public class SecurityProperties {

    /**
     * When true, all API requests must include header X-API-Key matching api-key.
     */
    private boolean apiKeyEnabled = true;

    private String apiKey = "dev-api-key-change-me";

    private String jwtSecret = "wisedata-jwt-secret-change-me-32ch";

    private int jwtExpireHours = 24;

    private String defaultAdminUsername = "admin";

    private String defaultAdminPassword = "admin@123";

    private String defaultAdminDisplayName = "平台管理员";
}
