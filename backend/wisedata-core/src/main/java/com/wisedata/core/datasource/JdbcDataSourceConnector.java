package com.wisedata.core.datasource;

import com.wisedata.common.exception.BizException;
import com.wisedata.common.util.ImportCellCoercer;
import com.wisedata.common.util.SqlIdentifierValidator;
import com.wisedata.core.datasource.model.ColumnSchema;
import com.wisedata.core.datasource.model.QueryResult;
import com.wisedata.core.datasource.model.TableSchema;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import lombok.extern.slf4j.Slf4j;

/**
 * JDBC 数据源连接器实现，提供连接测试、表结构读写与数据同步等能力。
 */
@Slf4j
public class JdbcDataSourceConnector implements DataSourceConnector {

    private static final Set<String> ALLOWED_SQL_TYPES = Set.of(
            "BIGINT", "INT", "INTEGER", "SMALLINT", "TINYINT",
            "DOUBLE", "FLOAT", "DECIMAL", "NUMERIC",
            "VARCHAR(255)", "VARCHAR(512)", "TEXT", "LONGTEXT",
            "DATE", "DATETIME", "TIMESTAMP", "TIME",
            "BOOLEAN", "BOOL", "BIT"
    );

    private final String jdbcUrl;
    private final String username;
    private final String password;
    private final String dialect;

    /**
     * 构造 JDBC 连接器。
     *
     * @param jdbcUrl  JDBC 连接 URL
     * @param username 数据库用户名
     * @param password 数据库密码
     * @param dialect  SQL 方言标识
     */
    public JdbcDataSourceConnector(String jdbcUrl, String username, String password, String dialect) {
        this.jdbcUrl = jdbcUrl;
        this.username = username;
        this.password = password;
        this.dialect = dialect;
    }

    /**
     * 获取当前连接器的 SQL 方言标识。
     *
     * @return 方言名称
     */
    @Override
    public String getDialect() {
        return dialect;
    }

    /**
     * 获取 JDBC 数据库连接。
     *
     * @return 新建立的连接
     * @throws SQLException 连接失败时抛出
     */
    private Connection getConnection() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, username, password);
    }

    /**
     * 测试数据源连接是否可用。
     *
     * @return 连接有效返回 true
     */
    @Override
    public boolean testConnection() {
        try (Connection conn = getConnection()) {
            return conn.isValid(3);
        } catch (SQLException e) {
            throw new BizException("connection failed: " + e.getMessage());
        }
    }

    /**
     * 列出指定 schema 下的表名。
     *
     * @param schema schema 名称，可为 null
     * @return 表名列表
     */
    @Override
    public List<String> listTables(String schema) {
        List<String> tables = new ArrayList<>();
        try (Connection conn = getConnection()) {
            var meta = conn.getMetaData();
            String catalog = conn.getCatalog();
            try (ResultSet rs = meta.getTables(catalog, schema, "%", new String[]{"TABLE"})) {
                while (rs.next()) {
                    tables.add(rs.getString("TABLE_NAME"));
                }
            }
        } catch (SQLException e) {
            throw new BizException("list tables failed: " + e.getMessage());
        }
        return tables;
    }

    /**
     * 读取表的列结构信息。
     *
     * @param tableName 表名
     * @return 表结构
     */
    @Override
    public TableSchema readSchema(String tableName) {
        SqlIdentifierValidator.validateTableName(tableName);
        try (Connection conn = getConnection()) {
            List<ColumnSchema> columns = readSchemaPreserveSource(conn, tableName);
            return TableSchema.builder().tableName(tableName).columns(columns).build();
        } catch (SQLException e) {
            throw new BizException("read schema failed: " + e.getMessage());
        }
    }

    /**
     * 按源库真实列类型读取结构（ODS 同步不在此处做类型归一化）。
     */
    private List<ColumnSchema> readSchemaPreserveSource(Connection conn, String tableName) throws SQLException {
        if ("MYSQL".equalsIgnoreCase(dialect)) {
            List<ColumnSchema> mysql = readMysqlInformationSchemaColumns(conn, tableName);
            if (!mysql.isEmpty()) {
                return mysql;
            }
        }
        return readJdbcMetaColumns(conn, tableName);
    }

    private List<ColumnSchema> readMysqlInformationSchemaColumns(Connection conn, String tableName)
            throws SQLException {
        String sql = """
                SELECT COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLUMN_COMMENT
                FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?
                ORDER BY ORDINAL_POSITION
                """;
        List<ColumnSchema> columns = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, tableName);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String ddlType = rs.getString("COLUMN_TYPE");
                    validateDdlType(ddlType);
                    columns.add(ColumnSchema.builder()
                            .name(rs.getString("COLUMN_NAME"))
                            .type(ddlType.trim())
                            .nullable("YES".equalsIgnoreCase(rs.getString("IS_NULLABLE")))
                            .comment(rs.getString("COLUMN_COMMENT"))
                            .build());
                }
            }
        }
        return columns;
    }

    private List<ColumnSchema> readJdbcMetaColumns(Connection conn, String tableName) throws SQLException {
        List<ColumnSchema> columns = new ArrayList<>();
        var meta = conn.getMetaData();
        String catalog = conn.getCatalog();
        try (ResultSet rs = meta.getColumns(catalog, null, tableName, "%")) {
            while (rs.next()) {
                String ddlType = formatJdbcColumnType(
                        rs.getString("TYPE_NAME"),
                        rs.getInt("COLUMN_SIZE"),
                        rs.getInt("DECIMAL_DIGITS"));
                columns.add(ColumnSchema.builder()
                        .name(rs.getString("COLUMN_NAME"))
                        .type(ddlType)
                        .nullable("YES".equalsIgnoreCase(rs.getString("IS_NULLABLE")))
                        .comment(rs.getString("REMARKS"))
                        .build());
            }
        }
        return columns;
    }

    /**
     * 将源表数据分页同步到目标表。
     *
     * @param sourceTable 源表名
     * @param targetTable 目标表名
     * @param batchSize   每批行数
     * @return 同步的总行数
     */
    @Override
    public long syncTable(String sourceTable, String targetTable, int batchSize) {
        SqlIdentifierValidator.validateTableName(sourceTable);
        SqlIdentifierValidator.validateTableName(targetTable);
        long total = 0;
        try (Connection conn = getConnection()) {
            conn.setAutoCommit(false);
            TableSchema schema = readSchema(sourceTable);
            recreateTable(conn, targetTable, schema.getColumns());
            String orderColumn = schema.getColumns().getFirst().getName();
            int offset = 0;
            while (true) {
                String pageSql = buildPagedSelect(sourceTable, orderColumn, batchSize, offset);
                List<Map<String, Object>> batch = fetchRows(conn, pageSql, null);
                if (batch.isEmpty()) {
                    break;
                }
                insertBatch(conn, targetTable, batch, schema.getColumns());
                total += batch.size();
                offset += batchSize;
            }
            conn.commit();
        } catch (SQLException e) {
            throw new BizException("sync table failed: " + e.getMessage());
        }
        return total;
    }

    /**
     * 执行 SQL 查询并返回结果。
     *
     * @param sql   SQL 语句
     * @param limit 行数上限，可为 null
     * @return 查询结果
     */
    @Override
    public QueryResult executeQuery(String sql, Integer limit) {
        return executeQuery(sql, limit, 0);
    }

    public QueryResult executeQuery(String sql, Integer limit, int queryTimeoutSeconds) {
        String finalSql = sql;
        if (limit != null && limit > 0 && !containsLimitClause(sql)) {
            finalSql = sql + " LIMIT " + limit;
        }
        try (Connection conn = getConnection()) {
            QueryFetch fetched = fetchRowsWithColumns(conn, finalSql, limit, queryTimeoutSeconds);
            return QueryResult.builder()
                    .columns(fetched.columns())
                    .rows(fetched.rows())
                    .totalRows(fetched.rows().size())
                    .build();
        } catch (SQLException e) {
            if (isQueryTimeout(e)) {
                throw new BizException("QUERY_TIMEOUT: 查询超时");
            }
            throw new BizException("query failed: " + e.getMessage());
        }
    }

    private static boolean isQueryTimeout(SQLException e) {
        if (e instanceof java.sql.SQLTimeoutException) {
            return true;
        }
        SQLException next = e.getNextException();
        while (next != null) {
            if (next instanceof java.sql.SQLTimeoutException) {
                return true;
            }
            next = next.getNextException();
        }
        String msg = e.getMessage();
        return msg != null && msg.toLowerCase(java.util.Locale.ROOT).contains("timeout");
    }

    /**
     * 按表名分页查询数据。
     *
     * @param tableName 表名
     * @param limit     每页行数
     * @param offset    偏移量
     * @return 分页查询结果
     */
    public QueryResult executePagedQuery(String tableName, int limit, int offset) {
        SqlIdentifierValidator.validateTableName(tableName);
        TableSchema schema = readSchema(tableName);
        if (schema.getColumns().isEmpty()) {
            return QueryResult.builder().columns(List.of()).rows(List.of()).totalRows(0).build();
        }
        String orderColumn = schema.getColumns().getFirst().getName();
        String sql = buildPagedSelect(tableName, orderColumn, limit, offset);
        QueryResult page = executeQuery(sql, null);
        if (page.getColumns().isEmpty()) {
            return QueryResult.builder()
                    .columns(schema.getColumns())
                    .rows(page.getRows())
                    .totalRows(page.getTotalRows())
                    .build();
        }
        return page;
    }

    /**
     * 从外部数据源导入表数据到当前库。
     *
     * @param source      源数据源连接器
     * @param sourceTable 源表名
     * @param targetTable 目标表名
     * @param batchSize   每批行数
     * @return 导入的总行数
     */
    public long importTableFromSource(DataSourceConnector source, String sourceTable, String targetTable,
                                      int batchSize) {
        SqlIdentifierValidator.validateTableName(sourceTable);
        SqlIdentifierValidator.validateTableName(targetTable);
        TableSchema schema = source.readSchema(sourceTable);
        if (schema.getColumns().isEmpty()) {
            throw new BizException("source table has no columns: " + sourceTable);
        }
        String orderColumn = schema.getColumns().getFirst().getName();
        try (Connection conn = getConnection()) {
            conn.setAutoCommit(false);
            try {
                recreateTable(conn, targetTable, schema.getColumns());
                int offset = 0;
                long total = 0;
                while (true) {
                    String pageSql = buildPagedSelectForConnector(source, sourceTable, orderColumn, batchSize, offset);
                    QueryResult batch = source.executeQuery(pageSql, null);
                    if (batch.getRows().isEmpty()) {
                        break;
                    }
                    insertBatch(conn, targetTable, batch.getRows(), schema.getColumns());
                    total += batch.getRows().size();
                    offset += batchSize;
                }
                conn.commit();
                return total;
            } catch (Exception e) {
                conn.rollback();
                if (e instanceof BizException bizException) {
                    throw bizException;
                }
                throw new BizException("import from source failed: " + e.getMessage());
            }
        } catch (SQLException e) {
            throw new BizException("import from source failed: " + e.getMessage());
        }
    }

    /**
     * 按源表结构建数仓表并写入至多 sampleRows 行（试同步）。
     */
    public long importSampleFromSource(DataSourceConnector source, String sourceTable, String targetTable,
                                       int sampleRows) {
        if (sampleRows <= 0) {
            throw new BizException("sample rows must be positive");
        }
        SqlIdentifierValidator.validateTableName(sourceTable);
        SqlIdentifierValidator.validateTableName(targetTable);
        TableSchema schema = source.readSchema(sourceTable);
        if (schema.getColumns().isEmpty()) {
            throw new BizException("source table has no columns: " + sourceTable);
        }
        String orderColumn = schema.getColumns().getFirst().getName();
        try (Connection conn = getConnection()) {
            conn.setAutoCommit(false);
            try {
                recreateTable(conn, targetTable, schema.getColumns());
                String pageSql = buildPagedSelectForConnector(source, sourceTable, orderColumn, sampleRows, 0);
                QueryResult batch = source.executeQuery(pageSql, null);
                insertBatch(conn, targetTable, batch.getRows(), schema.getColumns());
                conn.commit();
                return batch.getRows().size();
            } catch (Exception e) {
                conn.rollback();
                if (e instanceof BizException bizException) {
                    throw bizException;
                }
                throw new BizException("import sample from source failed: " + e.getMessage());
            }
        } catch (SQLException e) {
            throw new BizException("import sample from source failed: " + e.getMessage());
        }
    }

    /**
     * 重建表结构（先删后建）。
     *
     * @param tableName 表名
     * @param columns   列定义列表
     */
    @Override
    public void recreateTable(String tableName, List<ColumnSchema> columns) {
        SqlIdentifierValidator.validateTableName(tableName);
        try (Connection conn = getConnection()) {
            conn.setAutoCommit(false);
            recreateTable(conn, tableName, columns);
            conn.commit();
        } catch (SQLException e) {
            throw new BizException("recreate table failed: " + e.getMessage());
        }
    }

    /**
     * 向表中批量插入行数据。
     *
     * @param tableName 表名
     * @param rows      行数据列表
     */
    @Override
    public void insertRows(String tableName, List<Map<String, Object>> rows) {
        SqlIdentifierValidator.validateTableName(tableName);
        if (rows.isEmpty()) {
            return;
        }
        try (Connection conn = getConnection()) {
            insertBatch(conn, tableName, rows);
        } catch (SQLException e) {
            throw new BizException("insert rows failed: " + e.getMessage());
        }
    }

    /**
     * 重建表并全量替换数据。
     *
     * @param tableName 表名
     * @param columns   列定义列表
     * @param rows      行数据列表
     * @param batchSize 批处理大小
     * @return 写入行数
     */
    @Override
    public long replaceTableData(String tableName, List<ColumnSchema> columns, List<Map<String, Object>> rows, int batchSize) {
        SqlIdentifierValidator.validateTableName(tableName);
        validateColumns(columns);
        try (Connection conn = getConnection()) {
            conn.setAutoCommit(false);
            recreateTable(conn, tableName, columns);
            for (int i = 0; i < rows.size(); i += batchSize) {
                int end = Math.min(i + batchSize, rows.size());
                insertBatch(conn, tableName, rows.subList(i, end), columns);
            }
            conn.commit();
        } catch (SQLException e) {
            log.error("replace table data failed, table={}", tableName, e);
            throw new BizException("replace table data failed: " + e.getMessage());
        }
        return rows.size();
    }

    /**
     * 删除物理表（若存在）。
     *
     * @param tableName 表名
     */
    public void dropTableIfExists(String tableName) {
        SqlIdentifierValidator.validateTableName(tableName);
        try (Connection conn = getConnection();
             Statement drop = conn.createStatement()) {
            drop.execute("DROP TABLE IF EXISTS " + quote(tableName));
        } catch (SQLException e) {
            log.error("drop table failed, table={}", tableName, e);
            throw new BizException("drop table failed: " + e.getMessage());
        }
    }

    /**
     * 构建当前方言下的分页 SELECT 语句。
     *
     * @param tableName   表名
     * @param orderColumn 排序列名
     * @param limit       每页行数
     * @param offset      偏移量
     * @return 分页 SQL
     */
    public String buildPagedSelect(String tableName, String orderColumn, int limit, int offset) {
        return buildPagedSelectForDialect(dialect, tableName, orderColumn, limit, offset);
    }

    /**
     * 根据连接器方言构建分页 SELECT 语句。
     *
     * @param source      数据源连接器
     * @param tableName   表名
     * @param orderColumn 排序列名
     * @param limit       每页行数
     * @param offset      偏移量
     * @return 分页 SQL
     */
    public static String buildPagedSelectForConnector(DataSourceConnector source, String tableName,
                                                      String orderColumn, int limit, int offset) {
        return buildPagedSelectForDialect(source.getDialect(), tableName, orderColumn, limit, offset);
    }

    /**
     * 按指定方言构建分页 SELECT 语句。
     *
     * @param dialect     SQL 方言
     * @param tableName   表名
     * @param orderColumn 排序列名
     * @param limit       每页行数
     * @param offset      偏移量
     * @return 分页 SQL
     */
    public static String buildPagedSelectForDialect(String dialect, String tableName, String orderColumn,
                                                    int limit, int offset) {
        SqlIdentifierValidator.validateTableName(tableName);
        SqlIdentifierValidator.validateColumnName(orderColumn);
        return "SELECT * FROM " + quoteStatic(tableName, dialect)
                + " ORDER BY " + quoteStatic(orderColumn, dialect)
                + " LIMIT " + limit + " OFFSET " + offset;
    }

    /**
     * 在已有连接上删除并重建表。
     *
     * @param conn      数据库连接
     * @param tableName 表名
     * @param columns   列定义列表
     * @throws SQLException DDL 执行失败时抛出
     */
    private void recreateTable(Connection conn, String tableName, List<ColumnSchema> columns) throws SQLException {
        validateColumns(columns);
        try (Statement drop = conn.createStatement()) {
            drop.execute("DROP TABLE IF EXISTS " + quote(tableName));
        }
        StringBuilder ddl = new StringBuilder("CREATE TABLE ").append(quote(tableName)).append(" (");
        for (int i = 0; i < columns.size(); i++) {
            if (i > 0) {
                ddl.append(", ");
            }
            ColumnSchema column = columns.get(i);
            SqlIdentifierValidator.validateColumnName(column.getName());
            ddl.append(quote(column.getName())).append(" ").append(ddlTypeForColumn(column.getType()));
        }
        ddl.append(")");
        try (Statement create = conn.createStatement()) {
            create.execute(ddl.toString());
        }
    }

    /**
     * 校验列定义列表非空且列名合法。
     *
     * @param columns 列定义列表
     */
    private void validateColumns(List<ColumnSchema> columns) {
        if (columns == null || columns.isEmpty()) {
            throw new BizException("columns required");
        }
        for (ColumnSchema column : columns) {
            SqlIdentifierValidator.validateColumnName(column.getName());
        }
    }

    /**
     * 从结果集元数据提取列结构列表。
     *
     * @param meta 结果集元数据
     * @return 列结构列表
     * @throws SQLException 读取元数据失败时抛出
     */
    private List<ColumnSchema> toColumnSchemas(ResultSetMetaData meta) throws SQLException {
        List<ColumnSchema> columns = new ArrayList<>();
        for (int i = 1; i <= meta.getColumnCount(); i++) {
            columns.add(ColumnSchema.builder()
                    .name(meta.getColumnName(i))
                    .type(mapSqlType(meta.getColumnTypeName(i)))
                    .nullable(true)
                    .build());
        }
        return columns;
    }

    /**
     * 执行查询并将结果集转为行 Map 列表。
     *
     * @param conn  数据库连接
     * @param sql   SQL 语句
     * @param limit 最大行数，可为 null 表示不限制
     * @return 行数据列表
     * @throws SQLException 查询失败时抛出
     */
    private record QueryFetch(List<Map<String, Object>> rows, List<ColumnSchema> columns) {
    }

    private List<Map<String, Object>> fetchRows(Connection conn, String sql, Integer limit) throws SQLException {
        return fetchRowsWithColumns(conn, sql, limit, 0).rows();
    }

    private QueryFetch fetchRowsWithColumns(Connection conn, String sql, Integer limit, int queryTimeoutSeconds)
            throws SQLException {
        List<Map<String, Object>> rows = new ArrayList<>();
        List<ColumnSchema> columns = List.of();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            if (queryTimeoutSeconds > 0) {
                ps.setQueryTimeout(queryTimeoutSeconds);
            }
            try (ResultSet rs = ps.executeQuery()) {
                ResultSetMetaData meta = rs.getMetaData();
                columns = toColumnSchemas(meta);
                int colCount = meta.getColumnCount();
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= colCount; i++) {
                        row.put(meta.getColumnLabel(i), rs.getObject(i));
                    }
                    rows.add(row);
                    if (limit != null && rows.size() >= limit) {
                        break;
                    }
                }
            }
        }
        return new QueryFetch(rows, columns);
    }

    /**
     * 批量插入多行数据。
     *
     * @param conn  数据库连接
     * @param table 表名
     * @param rows  行数据列表
     * @throws SQLException 插入失败时抛出
     */
    private void insertBatch(Connection conn, String table, List<Map<String, Object>> rows) throws SQLException {
        insertBatch(conn, table, rows, null);
    }

    private void insertBatch(Connection conn, String table, List<Map<String, Object>> rows,
                             List<ColumnSchema> columns) throws SQLException {
        if (rows.isEmpty()) {
            return;
        }
        Map<String, String> columnTypes = indexColumnTypes(columns);
        LinkedHashSet<String> colSet = new LinkedHashSet<>();
        for (Map<String, Object> row : rows) {
            colSet.addAll(row.keySet());
        }
        List<String> cols = new ArrayList<>(colSet);
        StringBuilder sql = new StringBuilder("INSERT INTO ").append(quote(table)).append(" (");
        for (int i = 0; i < cols.size(); i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append(quote(cols.get(i)));
        }
        sql.append(") VALUES (");
        sql.append("?, ".repeat(cols.size()));
        sql.setLength(sql.length() - 2);
        sql.append(")");
        try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (Map<String, Object> row : rows) {
                for (int i = 0; i < cols.size(); i++) {
                    String columnName = cols.get(i);
                    Object raw = row.get(columnName);
                    Object value = ImportCellCoercer.coerce(raw, columnTypes.get(columnName));
                    ps.setObject(i + 1, value);
                }
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private Map<String, String> indexColumnTypes(List<ColumnSchema> columns) {
        Map<String, String> columnTypes = new HashMap<>();
        if (columns == null) {
            return columnTypes;
        }
        for (ColumnSchema column : columns) {
            columnTypes.put(column.getName(), column.getType());
        }
        return columnTypes;
    }

    /**
     * 按当前方言转义并包裹标识符。
     *
     * @param identifier 表名或列名
     * @return 转义后的标识符
     */
    private String quote(String identifier) {
        SqlIdentifierValidator.validate(identifier, "identifier");
        return quoteStatic(identifier, dialect);
    }

    /**
     * 按指定方言转义并包裹标识符。
     *
     * @param identifier 表名或列名
     * @param dialect    SQL 方言
     * @return 转义后的标识符
     */
    public static String quoteStatic(String identifier, String dialect) {
        SqlIdentifierValidator.validate(identifier, "identifier");
        if ("PGSQL".equals(dialect)) {
            return "\"" + identifier.replace("\"", "\"\"") + "\"";
        }
        return "`" + identifier.replace("`", "``") + "`";
    }

    private static final int DEFAULT_VARCHAR_LEN = 512;
    private static final int MAX_VARCHAR_LEN = 4096;

    private String ddlTypeForColumn(String type) {
        if (type == null || type.isBlank()) {
            return "TEXT";
        }
        String ddl = mapSqlType(type.trim(), 0, 0);
        validateDdlType(ddl);
        return ddl;
    }

    private static void validateDdlType(String sqlType) {
        if (sqlType == null || sqlType.isBlank()) {
            throw new BizException("column type is required");
        }
        String t = sqlType.trim();
        if (t.contains(";") || t.contains("--") || t.contains("/*") || t.contains("*/")) {
            throw new BizException("invalid column type: " + sqlType);
        }
    }

    /**
     * 非 MySQL 或无法读 information_schema 时，按 JDBC 元数据拼出与源库一致的类型声明。
     */
    private static String formatJdbcColumnType(String typeName, int columnSize, int decimalDigits) {
        if (typeName == null || typeName.isBlank()) {
            return "TEXT";
        }
        String raw = typeName.trim();
        String base = raw.toUpperCase(Locale.ROOT);
        int paren = base.indexOf('(');
        if (paren > 0) {
            validateDdlType(raw);
            return raw;
        }
        return switch (base) {
            case "DECIMAL", "NUMERIC" -> columnSize > 0
                    ? base + "(" + columnSize + "," + Math.max(decimalDigits, 0) + ")"
                    : "DECIMAL(18,4)";
            case "VARCHAR", "CHAR", "VARBINARY", "BINARY" -> {
                int len = columnSize > 0 ? columnSize : ("CHAR".equals(base) ? 1 : DEFAULT_VARCHAR_LEN);
                yield base + "(" + Math.min(len, MAX_VARCHAR_LEN) + ")";
            }
            case "BIT" -> columnSize > 0 ? "BIT(" + columnSize + ")" : "BIT(1)";
            case "TINYINT", "SMALLINT", "MEDIUMINT", "INT", "INTEGER", "BIGINT" -> {
                String intType = "INTEGER".equals(base) ? "INT" : base;
                yield columnSize > 0 ? intType + "(" + columnSize + ")" : intType;
            }
            case "FLOAT", "DOUBLE" -> columnSize > 0 && decimalDigits >= 0
                    ? base + "(" + columnSize + "," + decimalDigits + ")"
                    : base;
            default -> base;
        };
    }

    /**
     * 将数据库类型名映射为允许的 DDL 类型（无长度元数据时使用）。
     */
    private String mapSqlType(String typeName) {
        return mapSqlType(typeName, 0, 0);
    }

    /**
     * 将 JDBC 列类型映射为数仓 DDL 类型；MySQL 要求 VARCHAR/CHAR 必须带长度。
     *
     * @param typeName       TYPE_NAME
     * @param columnSize     COLUMN_SIZE（VARCHAR 长度或 DECIMAL 精度）
     * @param decimalDigits  DECIMAL_DIGITS（小数位）
     */
    private String mapSqlType(String typeName, int columnSize, int decimalDigits) {
        if (typeName == null || typeName.isBlank()) {
            return "VARCHAR(" + DEFAULT_VARCHAR_LEN + ")";
        }
        String normalized = typeName.trim().toUpperCase(Locale.ROOT);
        if (normalized.equals("STRING")) {
            return "VARCHAR(" + DEFAULT_VARCHAR_LEN + ")";
        }
        if (normalized.equals("NUMBER")) {
            return "DOUBLE";
        }
        if (normalized.startsWith("VARCHAR")) {
            if (normalized.contains("(")) {
                return normalized.length() > 48 ? "VARCHAR(" + DEFAULT_VARCHAR_LEN + ")" : normalized;
            }
            return "VARCHAR(" + effectiveVarcharLength(columnSize) + ")";
        }
        if (normalized.equals("CHAR") || (normalized.startsWith("CHAR") && !normalized.contains("("))) {
            int len = columnSize > 0 ? Math.min(columnSize, 255) : 64;
            return "VARCHAR(" + effectiveVarcharLength(len) + ")";
        }
        for (String allowed : ALLOWED_SQL_TYPES) {
            if (normalized.equals(allowed) || normalized.startsWith(allowed + "(")) {
                return normalized;
            }
        }
        if (normalized.contains("INT")) {
            return "BIGINT";
        }
        if (normalized.contains("DECIMAL") || normalized.contains("NUMERIC")) {
            if (normalized.contains("(")) {
                return normalized;
            }
            int precision = columnSize > 0 ? Math.min(columnSize, 65) : 18;
            int scale = decimalDigits >= 0 ? Math.min(decimalDigits, 30) : 4;
            if (scale > precision) {
                scale = Math.min(scale, precision);
            }
            return "DECIMAL(" + precision + "," + scale + ")";
        }
        if (normalized.contains("DOUBLE") || normalized.contains("FLOAT")) {
            return "DOUBLE";
        }
        if (normalized.contains("TEXT") || normalized.contains("CLOB")) {
            return "TEXT";
        }
        if (normalized.contains("BLOB") || normalized.contains("BINARY")) {
            return "BLOB";
        }
        if (normalized.contains("DATE") || normalized.contains("TIME")) {
            return normalized.contains("TIME") && !normalized.contains("DATE") ? "TIMESTAMP" : "DATETIME";
        }
        if (normalized.contains("BOOL") || normalized.contains("BIT")) {
            return "BOOLEAN";
        }
        return "VARCHAR(" + DEFAULT_VARCHAR_LEN + ")";
    }

    private static int effectiveVarcharLength(int columnSize) {
        if (columnSize <= 0) {
            return DEFAULT_VARCHAR_LEN;
        }
        return Math.min(Math.max(columnSize, 1), MAX_VARCHAR_LEN);
    }

    /**
     * 判断 SQL 是否已包含 LIMIT 子句。
     *
     * @param sql SQL 语句
     * @return 已包含 LIMIT 返回 true
     */
    private boolean containsLimitClause(String sql) {
        return sql.toLowerCase().matches("(?s).*\\blimit\\s+\\d+.*");
    }
}
