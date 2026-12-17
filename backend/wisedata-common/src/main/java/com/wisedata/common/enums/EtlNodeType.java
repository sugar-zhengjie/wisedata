package com.wisedata.common.enums;

import java.util.Locale;
import java.util.Set;

public enum EtlNodeType {
    /** 流程入口：从项目数据集加载，不调用 Agent */
    INPUT(false, null),
    /** 流程出口：登记/更新数仓分层数据集 */
    OUTPUT(false, null),

    /** 选择列 */
    SELECT_COLUMNS(true, "选择需要保留的字段。请使用 selectColumns，并用 previewSample 确认结果。"),
    /** 筛选行 */
    FILTER_ROWS(true, "按条件筛选行。请使用 filterRows，并用 previewSample 确认结果。"),
    /** 去重 */
    DEDUPLICATE(true, "按指定列去重。请使用 distinctRows，并用 previewSample 确认结果。"),
    /** 分组聚合 */
    GROUP_AGGREGATE(true, "分组并聚合指标。请使用 groupAggregate 完成汇总。"),
    /** 表关联 */
    JOIN(true, "与另一张上游数据集关联。请使用 joinDatasets（多表输入时注意 storageKey）。"),
    /** 空值填充 */
    FILL_NULL(true, "填充空值。请使用 fillNull。"),
    /** 值替换 */
    REPLACE_VALUES(true, "替换列中的取值。请使用 replaceValues。"),
    /** 新增计算列 */
    ADD_COLUMN(true, "新增派生列。请使用 addComputedColumn。"),
    /** 合并列 */
    MERGE_COLUMNS(true, "将多列合并为一列。请使用 mergeColumns。"),
    /** 行合并 */
    UNION_ROWS(true, "纵向合并多数据集。请使用 unionRows。"),
    /** 行转列（透视） */
    ROW_TO_COLUMN(true, "行转列：将透视列取值展开为新列。请使用 pivotRowsToColumns。"),
    /** 列转行（逆透视） */
    COLUMN_TO_ROW(true, "列转行：将多列熔化为属性名+属性值。请使用 unpivotColumnsToRows。"),
    /** 排序 */
    SORT_ROWS(true, "按字段排序。请使用 sortRows。"),
    /** 矩阵转置 */
    MATRIX_TRANSPOSE(true, "行列转置。请使用 matrixTranspose。");

    private static final Set<String> LEGACY_CLEAN = Set.of("NORMALIZE", "CLEAN", "PASS");

    private final boolean transform;
    private final String defaultInstruction;

    EtlNodeType(boolean transform, String defaultInstruction) {
        this.transform = transform;
        this.defaultInstruction = defaultInstruction;
    }

    public boolean isTransform() {
        return transform;
    }

    public boolean isInputOrOutput() {
        return this == INPUT || this == OUTPUT;
    }

    public String getDefaultInstruction() {
        return defaultInstruction;
    }

    /**
     * 根据字符串解析 ETL 节点类型；兼容旧版 NORMALIZE / CLEAN / PASS。
     */
    public static EtlNodeType from(String value) {
        if (value == null || value.isBlank()) {
            return FILTER_ROWS;
        }
        String v = value.toUpperCase(Locale.ROOT);
        if ("NORMALIZE".equals(v) || "CLEAN".equals(v)) {
            return FILTER_ROWS;
        }
        if ("PASS".equals(v)) {
            return DEDUPLICATE;
        }
        try {
            return valueOf(v);
        } catch (IllegalArgumentException e) {
            if (LEGACY_CLEAN.contains(v)) {
                return FILTER_ROWS;
            }
            throw new com.wisedata.common.exception.BizException("unknown etl node type: " + value);
        }
    }

    public static boolean isLegacyLabel(String value) {
        return value != null && LEGACY_CLEAN.contains(value.toUpperCase(Locale.ROOT));
    }
}