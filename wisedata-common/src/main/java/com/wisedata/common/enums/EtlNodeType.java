package com.wisedata.common.enums;

public enum EtlNodeType {
    /** 查询澄清与规范化，不执行数据变换 */
    NORMALIZE,
    /** 数据清洗（执行前会自动先做 NORMALIZE） */
    CLEAN,
    /** 透传 / 复用上游，不做变换 */
    PASS;

    /**
     * 根据字符串解析 ETL 节点类型，空值默认返回 CLEAN。
     *
     * @param value 类型名称
     * @return 对应的枚举值
     */
    public static EtlNodeType from(String value) {
        if (value == null || value.isBlank()) {
            return CLEAN;
        }
        try {
            return valueOf(value.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new com.wisedata.common.exception.BizException("unknown etl node type: " + value);
        }
    }
}
