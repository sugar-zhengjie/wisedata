package com.wisedata.core.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * ETL 运行配置，前缀 wisedata.etl。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "wisedata.etl")
public class EtlProperties {

    private int previewMaxRows = 1000;
    private String tempTablePrefix = "etl_tmp_";
    private boolean requireApprovalForFull = true;
    private boolean reapprovalOnGraphChange = true;
    private boolean allowPreviewWithoutApproval = true;
}
