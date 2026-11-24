package com.wisedata.core.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 数仓 JDBC 连接与批处理配置，前缀 wisedata.warehouse。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "wisedata.warehouse")
public class WarehouseProperties {

    private String url = "jdbc:mysql://localhost:3306/wise_data_dw?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai";
    private String username = "root";
    private String password = "root";
    private String dialect = "MYSQL";
    private int batchSize = 1000;
    /** 为 true 时 replaceColumns 对数仓物理表执行 ADD COLUMN（MySQL） */
    private boolean allowDdlAlter = false;
}
