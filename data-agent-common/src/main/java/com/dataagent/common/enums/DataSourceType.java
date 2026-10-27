package com.dataagent.common.enums;

public enum DataSourceType {
    MYSQL,
    PGSQL,
    DORIS;

    /**
     * 根据字符串解析数据源类型。
     *
     * @param value 类型名称
     * @return 对应的枚举值
     */
    public static DataSourceType from(String value) {
        try {
            return valueOf(value);
        } catch (IllegalArgumentException e) {
            throw new com.dataagent.common.exception.BizException("unknown datasource type: " + value);
        }
    }
}
