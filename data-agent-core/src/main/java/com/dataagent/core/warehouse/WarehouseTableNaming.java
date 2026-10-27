package com.dataagent.core.warehouse;

import com.dataagent.common.exception.BizException;
import com.dataagent.common.util.SqlIdentifierValidator;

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
     * 生成数仓物理表名：{layer}_{code}，例如 ods_order。
     *
     * @param layer 数据层
     * @param code  数据集编码
     * @return 物理表名
     */
    public static String tableName(String layer, String code) {
        String normalizedLayer = normalizeLayer(layer);
        String normalizedCode = normalizeCode(code);
        return normalizedLayer + "_" + normalizedCode;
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
     * 生成 ETL 节点运行中间表名：{prefix}{flowId}_r{jobRunId}_n{nodeId}。
     *
     * @param prefix   表名前缀
     * @param flowId   流程 ID
     * @param jobRunId 作业运行 ID
     * @param nodeId   节点 ID
     * @return 物理表名
     */
    public static String etlNodeRunTable(String prefix, long flowId, long jobRunId, long nodeId) {
        String normalizedPrefix = normalizeSegment(prefix == null || prefix.isBlank() ? "etl_tmp_" : prefix);
        if (!normalizedPrefix.endsWith("_")) {
            normalizedPrefix = normalizedPrefix + "_";
        }
        String tableName = normalizedPrefix + flowId + "_r" + jobRunId + "_n" + nodeId;
        if (tableName.length() > 64) {
            throw new BizException("etl warehouse table name too long: " + tableName);
        }
        SqlIdentifierValidator.validateTableName(tableName);
        return tableName;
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
