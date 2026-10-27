package com.dataagent.core.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * ETL 运行配置，前缀 data-agent.etl。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "data-agent.etl")
public class EtlProperties {

    private int previewMaxRows = 100;
    private String tempTablePrefix = "etl_tmp_";
}
