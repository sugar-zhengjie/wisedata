package com.wisedata.core.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "wisedata.analytics")
public class AnalyticsProperties {

    /** 定时刷新无保存身份时使用的项目角色（仅行级策略） */
    private String scheduleDefaultRole = "VIEWER";
    private int queryTimeoutSeconds = 60;
    private double qualityNullRateThreshold = 0.3;
    private int qualityMinDistinct = 2;
    private int qualityMinSampleRows = 10;
}