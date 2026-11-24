package com.wisedata.core.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * PgVector 向量库 JDBC 连接配置，前缀 wisedata.pgvector。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "wisedata.pgvector")
public class PgVectorProperties {

    private String url = "jdbc:postgresql://localhost:5432/wise_data_vector";
    private String username = "postgres";
    private String password = "postgres";
    private String driverClassName = "org.postgresql.Driver";
}
