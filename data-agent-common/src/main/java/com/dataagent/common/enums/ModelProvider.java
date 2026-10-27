package com.dataagent.common.enums;

import com.dataagent.common.exception.BizException;

public enum ModelProvider {
    OPENAI,
    DASHSCOPE;

    /**
     * 根据字符串解析模型提供商，空值或不支持的值抛出业务异常。
     *
     * @param provider 提供商标识
     * @return 对应的枚举值
     */
    public static ModelProvider from(String provider) {
        if (provider == null || provider.isBlank()) {
            throw new BizException("model provider is required");
        }
        try {
            return ModelProvider.valueOf(provider.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BizException("unsupported model provider: " + provider);
        }
    }
}
