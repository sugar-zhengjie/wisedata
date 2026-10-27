package com.dataagent.core.datasource;

import com.dataagent.core.datasource.model.ColumnSchema;
import com.dataagent.core.datasource.model.QueryResult;
import com.dataagent.core.datasource.model.TableSchema;

import java.util.List;
import java.util.Map;

/**
 * 数据源连接器接口，封装 JDBC 等数据源的读写操作。
 */
public interface DataSourceConnector {

    /**
     * 获取 SQL 方言标识。
     *
     * @return 方言名称，如 MYSQL、PGSQL
     */
    String getDialect();

    /**
     * 测试数据源连接是否可用。
     *
     * @return 连接有效返回 true
     */
    boolean testConnection();

    /**
     * 列出指定 schema 下的表名。
     *
     * @param schema schema 名称，可为 null
     * @return 表名列表
     */
    List<String> listTables(String schema);

    /**
     * 读取表的列结构信息。
     *
     * @param tableName 表名
     * @return 表结构
     */
    TableSchema readSchema(String tableName);

    /**
     * 将源表数据同步到目标表。
     *
     * @param sourceTable 源表名
     * @param targetTable 目标表名
     * @param batchSize   批处理大小
     * @return 同步行数
     */
    long syncTable(String sourceTable, String targetTable, int batchSize);

    /**
     * 执行 SQL 查询。
     *
     * @param sql   SQL 语句
     * @param limit 行数上限，可为 null
     * @return 查询结果
     */
    QueryResult executeQuery(String sql, Integer limit);

    /**
     * 重建表结构（先删后建）。
     *
     * @param tableName 表名
     * @param columns   列定义列表
     */
    void recreateTable(String tableName, List<ColumnSchema> columns);

    /**
     * 向表中批量插入行数据。
     *
     * @param tableName 表名
     * @param rows      行数据列表
     */
    void insertRows(String tableName, List<Map<String, Object>> rows);

    /**
     * 重建表并全量替换数据。
     *
     * @param tableName 表名
     * @param columns   列定义列表
     * @param rows      行数据列表
     * @param batchSize 批处理大小
     * @return 写入行数
     */
    long replaceTableData(String tableName, List<ColumnSchema> columns, List<Map<String, Object>> rows, int batchSize);
}
