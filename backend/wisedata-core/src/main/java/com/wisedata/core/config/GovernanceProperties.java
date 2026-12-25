package com.wisedata.core.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "wisedata.governance")
public class GovernanceProperties {

    /** 为 true 时直接 publishMetric 被拒绝，须走 submit 审批 */
    private boolean metricPublishApproval = false;
}