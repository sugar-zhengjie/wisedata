package com.wisedata.server.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Data
@Configuration
@ConfigurationProperties(prefix = "wisedata.logging.http")
public class HttpLoggingProperties {

    private boolean enabled = true;

    /** 慢请求阈值（毫秒），超过则 WARN */
    private long slowThresholdMs = 3_000L;

    /** 高频只读接口记 DEBUG，减轻日志噪音 */
    private boolean workflowStepsAtDebug = true;
}