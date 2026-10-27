package com.dataagent.core.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 数仓 JDBC 连接与批处理配置，前缀 data-agent.warehouse。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "data-agent.warehouse")
public class WarehouseProperties {

    private String url = "jdbc:mysql://localhost:3306/ai_agent_dw?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai";
    private String username = "root";
    private String password = "root";
    private String dialect = "MYSQL";
    private int batchSize = 1000;
}
