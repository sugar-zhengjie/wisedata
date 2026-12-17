package com.wisedata.core.warehouse;

import com.wisedata.common.exception.BizException;
import com.wisedata.common.util.SqlIdentifierValidator;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 数仓物理表命名规则工具类。
 */
public final class WarehouseTableNaming {

    private static final Pattern CODE_PATTERN = Pattern.compile("^[a-z][a-z0-9_]*$");

    /**
     * 私有构造，禁止实例化。
     */
    private WarehouseTableNaming() {
    }

  /**
     * 生成数仓物理表名：{projectCode}_{layer}_{code}，例如 sales_ods_order。
     */
    public static String tableName(String projectCode, String layer, String code) {
        String normalizedProject = normalizeProjectCode(projectCode);
        String normalizedLayer = normalizeLayer(layer);
        String normalizedCode = normalizeCode(code);
        String table = normalizedProject + "_" + normalizedLayer + "_" + normalizedCode;
        if (table.length() > 64) {
            throw new BizException("warehouse table name too long: " + table);
        }
        SqlIdentifierValidator.validateTableName(table);
        return table;
    }

    /**
     * 使用当前线程项目上下文生成物理表名。
     */
    public static String tableNameForContext(String layer, String code) {
        return tableName(com.wisedata.common.context.ProjectContextHolder.requireProjectCode(), layer, code);
    }

    /**
     * @deprecated 使用 {@link #tableNameForContext(String, String)} 或三参形式
     */
    @Deprecated
    public static String tableName(String layer, String code) {
        return tableNameForContext(layer, code);
    }

    public static String normalizeProjectCode(String projectCode) {
        String normalized = normalizeSegment(projectCode);
        if (normalized.isBlank() || !CODE_PATTERN.matcher(normalized).matches()) {
            throw new BizException("invalid project code: " + projectCode);
        }
        return normalized;
    }

    /**
     * 规范化并校验数据层标识。
     *
     * @param layer 原始层名
     * @return 小写下划线格式的层名
     */
    public static String normalizeLayer(String layer) {
        String normalized = normalizeSegment(layer);
        if (!CODE_PATTERN.matcher(normalized).matches()) {
            throw new BizException("invalid dataset layer: " + layer + ", use lowercase letters, digits and underscore");
        }
        return normalized;
    }

    /**
     * 规范化并校验数据集编码。
     *
     * @param code 原始编码
     * @return 小写下划线格式的编码
     */
    public static String normalizeCode(String code) {
        String normalized = normalizeSegment(code);
        if (!CODE_PATTERN.matcher(normalized).matches()) {
            throw new BizException("invalid dataset code: " + code + ", use lowercase letters, digits and underscore");
        }
        return normalized;
    }

    /**
     * 生成 ETL 节点运行物理表名：{projectCode}_etl_f{flowId}_r{jobRunId}_n{nodeId}。
     * 与分层表命名一致，便于按项目隔离中间结果。
     */
    /**
     * 节点稳定数仓表（不随 jobRunId 变化），重跑时优先覆盖 {@link com.wisedata.core.entity.DsDataset#getStorageRef()}，否则使用该表名。
     */
    public static String etlNodeCanonicalTable(String projectCode, long flowId, long nodeId) {
        String project = normalizeProjectCode(projectCode);
        String suffix = "f" + flowId + "_n" + nodeId;
        String tableName = project + "_etl_" + suffix;
        if (tableName.length() > 64) {
            throw new BizException("etl warehouse table name too long: " + tableName);
        }
        SqlIdentifierValidator.validateTableName(tableName);
        return tableName;
    }

    public static String etlNodeRunTable(String projectCode, long flowId, long jobRunId, long nodeId) {
        String project = normalizeProjectCode(projectCode);
        String suffix = "f" + flowId + "_r" + jobRunId + "_n" + nodeId;
        String tableName = project + "_etl_" + suffix;
        if (tableName.length() > 64) {
            throw new BizException("etl warehouse table name too long: " + tableName);
        }
        SqlIdentifierValidator.validateTableName(tableName);
        return tableName;
    }

    /** ETL 节点在数据集目录中的 code：f{flowId}_{nodeKey} */
    public static String etlNodeDatasetCode(long flowId, String nodeKey) {
        String nk = normalizeSegment(nodeKey != null ? nodeKey : "node");
        if (!CODE_PATTERN.matcher(nk).matches()) {
            nk = "n" + Math.abs((nodeKey != null ? nodeKey : "x").hashCode());
        }
        return normalizeCode("f" + flowId + "_" + nk);
    }

    /**
     * 规范化命名片段：小写、空格与连字符转下划线。
     *
     * @param value 原始值
     * @return 规范化后的片段
     */
    private static String normalizeSegment(String value) {
        if (value == null) {
            return "";
        }
        return value.trim()
                .toLowerCase(Locale.ROOT)
                .replace('-', '_')
                .replace(' ', '_');
    }
}
