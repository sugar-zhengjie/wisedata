package com.dataagent.common.enums;

public enum ModelType {
    CHAT,
    EMBEDDING,
    RERANK;

    /**
     * 根据字符串解析模型类型。
     *
     * @param value 类型名称
     * @return 对应的枚举值
     */
    public static ModelType from(String value) {
        try {
            return valueOf(value);
        } catch (IllegalArgumentException e) {
            throw new com.dataagent.common.exception.BizException("unknown model type: " + value);
        }
    }
}
