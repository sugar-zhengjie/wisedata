package com.wisedata.core.warehouse;

import com.wisedata.common.exception.BizException;
import com.wisedata.common.util.SqlIdentifierValidator;
import com.wisedata.core.datasource.DataSourceConnector;
import com.wisedata.core.datasource.JdbcDataSourceConnector;
import com.wisedata.core.datasource.model.ColumnSchema;
import com.wisedata.core.datasource.model.QueryResult;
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

    /**
     * 建表并从源库写入最多 sampleRows 行，用于注册 ODS 试同步。
     */
    public long copySampleFromSource(DataSourceConnector source, String sourceTable, String targetTable, int sampleRows) {
        SqlIdentifierValidator.validateTableName(sourceTable);
        SqlIdentifierValidator.validateTableName(targetTable);
        return warehouse().importSampleFromSource(source, sourceTable, targetTable, sampleRows);
    }

    /**
     * 删除数仓中的物理表（若存在）。
     *
     * @param tableName 物理表名
     */
    public void dropTableIfExists(String tableName) {
        SqlIdentifierValidator.validateTableName(tableName);
        warehouse().dropTableIfExists(tableName);
    }
}
