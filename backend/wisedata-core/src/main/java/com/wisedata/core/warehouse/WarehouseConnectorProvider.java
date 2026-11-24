package com.wisedata.core.warehouse;

import com.wisedata.core.config.WarehouseProperties;
import com.wisedata.core.datasource.DataSourceConnector;
import com.wisedata.core.datasource.JdbcDataSourceConnector;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 数仓 JDBC 连接器提供者。
 */
@Component
@RequiredArgsConstructor
public class WarehouseConnectorProvider {

    private final WarehouseProperties warehouseProperties;

    /**
     * 创建数仓 JDBC 连接器实例。
     *
     * @return 数据源连接器
     */
    public DataSourceConnector getConnector() {
        return new JdbcDataSourceConnector(
                warehouseProperties.getUrl(),
                warehouseProperties.getUsername(),
                warehouseProperties.getPassword(),
                warehouseProperties.getDialect()
        );
    }

    /**
     * 获取数仓批量读写批次大小。
     *
     * @return 批处理行数
     */
    public int getBatchSize() {
        return warehouseProperties.getBatchSize();
    }
}
