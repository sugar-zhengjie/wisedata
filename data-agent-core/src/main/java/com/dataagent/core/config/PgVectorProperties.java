package com.dataagent.core.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * PgVector 向量库 JDBC 连接配置，前缀 data-agent.pgvector。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "data-agent.pgvector")
public class PgVectorProperties {

    private String url = "jdbc:postgresql://localhost:5432/ai_agent_vector";
    private String username = "postgres";
    private String password = "postgres";
    private String driverClassName = "org.postgresql.Driver";
}
