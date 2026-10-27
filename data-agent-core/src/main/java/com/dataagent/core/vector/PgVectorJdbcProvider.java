package com.dataagent.core.vector;

import com.dataagent.core.config.PgVectorProperties;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * PgVector 向量库 JDBC 连接池提供者。
 */
@Component
@RequiredArgsConstructor
public class PgVectorJdbcProvider {

    private final PgVectorProperties pgVectorProperties;

    private volatile HikariDataSource dataSource;
    private volatile JdbcTemplate jdbcTemplate;

    /**
     * 获取 PgVector 用的 JdbcTemplate，懒初始化连接池。
     *
     * @return JdbcTemplate 实例
     */
    public JdbcTemplate getJdbcTemplate() {
        if (jdbcTemplate == null) {
            synchronized (this) {
                if (jdbcTemplate == null) {
                    HikariDataSource ds = new HikariDataSource();
                    ds.setJdbcUrl(pgVectorProperties.getUrl());
                    ds.setUsername(pgVectorProperties.getUsername());
                    ds.setPassword(pgVectorProperties.getPassword());
                    ds.setDriverClassName(pgVectorProperties.getDriverClassName());
                    dataSource = ds;
                    jdbcTemplate = new JdbcTemplate(ds);
                }
            }
        }
        return jdbcTemplate;
    }

    /**
     * 容器销毁时关闭连接池。
     */
    @PreDestroy
    public void shutdown() {
        if (dataSource != null) {
            dataSource.close();
        }
    }
}
