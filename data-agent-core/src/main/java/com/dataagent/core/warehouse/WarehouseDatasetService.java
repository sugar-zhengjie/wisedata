package com.dataagent.core.warehouse;

import com.dataagent.common.exception.BizException;
import com.dataagent.common.util.SqlIdentifierValidator;
import com.dataagent.core.datasource.DataSourceConnector;
import com.dataagent.core.datasource.JdbcDataSourceConnector;
import com.dataagent.core.datasource.model.ColumnSchema;
import com.dataagent.core.datasource.model.QueryResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 数仓数据集表读写服务。
 */
@Service
@RequiredArgsConstructor
public class WarehouseDatasetService {

    private final WarehouseConnectorProvider warehouseConnectorProvider;

    /**
     * 获取 JDBC 数仓连接器。
     *
     * @return JDBC 连接器
     */
    public JdbcDataSourceConnector warehouse() {
        DataSourceConnector connector = warehouseConnectorProvider.getConnector();
        if (!(connector instanceof JdbcDataSourceConnector jdbcConnector)) {
            throw new BizException("warehouse connector must be JDBC based");
        }
        return jdbcConnector;
    }

    /**
     * 预览表数据，限制返回行数。
     *
     * @param tableName 表名
     * @param limit     行数上限
     * @return 查询结果
     */
    public QueryResult preview(String tableName, int limit) {
        SqlIdentifierValidator.validateTableName(tableName);
        String sql = "SELECT * FROM " + warehouse().quoteStatic(tableName, warehouse().getDialect());
        return warehouse().executeQuery(sql, limit);
    }

    /**
     * 分页加载表数据。
     *
     * @param tableName 表名
     * @param limit     页大小
     * @param offset    偏移量
     * @return 查询结果
     */
    public QueryResult loadPage(String tableName, int limit, int offset) {
        return warehouse().executePagedQuery(tableName, limit, offset);
    }

    /**
     * 重建表并全量写入数据。
     *
     * @param tableName 表名
     * @param columns   列定义
     * @param rows      行数据
     * @return 写入行数
     */
    public long replaceTable(String tableName, List<ColumnSchema> columns, List<Map<String, Object>> rows) {
        SqlIdentifierValidator.validateTableName(tableName);
        return warehouse().replaceTableData(tableName, columns, rows, warehouseConnectorProvider.getBatchSize());
    }

    /**
     * 从外部数据源复制表到数仓。
     *
     * @param source       源连接器
     * @param sourceTable  源表名
     * @param targetTable  目标表名
     * @return 复制行数
     */
    public long copyFromSource(DataSourceConnector source, String sourceTable, String targetTable) {
        SqlIdentifierValidator.validateTableName(sourceTable);
        SqlIdentifierValidator.validateTableName(targetTable);
        return warehouse().importTableFromSource(source, sourceTable, targetTable, warehouseConnectorProvider.getBatchSize());
    }
}
