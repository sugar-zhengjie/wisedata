package com.dataagent.core.util;

import com.dataagent.core.entity.AiModelConfig;
import com.dataagent.core.entity.DsDatasource;

/**
 * 敏感数据脱敏工具，用于 API 响应前清除密钥字段。
 */
public final class SensitiveDataSanitizer {

    /**
     * 私有构造，禁止实例化。
     */
    private SensitiveDataSanitizer() {
    }

    /**
     * 清除模型配置中的 API 密钥密文。
     *
     * @param model 模型配置，可为 null
     * @return 脱敏后的同一对象
     */
    public static AiModelConfig maskModel(AiModelConfig model) {
        if (model != null) {
            model.setApiKeyCipher(null);
        }
        return model;
    }

    /**
     * 清除数据源配置中的密码密文。
     *
     * @param datasource 数据源配置，可为 null
     * @return 脱敏后的同一对象
     */
    public static DsDatasource maskDatasource(DsDatasource datasource) {
        if (datasource != null) {
            datasource.setPasswordCipher(null);
        }
        return datasource;
    }
}
