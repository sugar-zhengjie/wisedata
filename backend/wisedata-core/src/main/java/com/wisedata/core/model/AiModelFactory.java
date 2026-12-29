package com.wisedata.core.model;

import com.wisedata.common.enums.ModelProvider;
import com.wisedata.common.exception.BizException;
import com.wisedata.common.util.CredentialEncryptor;
import com.wisedata.core.entity.AiModelConfig;
import com.wisedata.core.model.dto.ModelExtraParams;
import com.alibaba.cloud.ai.dashscope.api.DashScopeApi;
import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatModel;
import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatOptions;
import com.alibaba.cloud.ai.dashscope.embedding.text.DashScopeEmbeddingModel;
import com.alibaba.cloud.ai.dashscope.embedding.text.DashScopeEmbeddingOptions;
import com.wisedata.common.util.OpenAiCompatibleBaseUrl;
import com.wisedata.common.util.UrlValidator;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.document.MetadataMode;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * AI 模型实例工厂，按提供商构建 Chat 与 Embedding 模型。
 */
@Component
@RequiredArgsConstructor
public class AiModelFactory {

    private final CredentialEncryptor credentialEncryptor;
    private final ModelParamsParser modelParamsParser;

    /**
     * 根据配置构建 Chat 模型。
     *
     * @param config 模型配置
     * @return Chat 模型实例
     */
    public ChatModel buildChatModel(AiModelConfig config) {
        ModelExtraParams params = modelParamsParser.parse(config.getExtraParams());
        return switch (ModelProvider.from(config.getProvider())) {
            case OPENAI -> buildOpenAiChatModel(config, params);
            case DASHSCOPE -> buildDashScopeChatModel(config, params);
        };
    }

    /**
     * 根据配置构建 Embedding 模型。
     *
     * @param config 模型配置
     * @return Embedding 模型实例
     */
    public EmbeddingModel buildEmbeddingModel(AiModelConfig config) {
        ModelExtraParams params = modelParamsParser.parse(config.getExtraParams());
        return switch (ModelProvider.from(config.getProvider())) {
            case OPENAI -> buildOpenAiEmbeddingModel(config, params);
            case DASHSCOPE -> buildDashScopeEmbeddingModel(config, params);
        };
    }

    /**
     * 构建 OpenAI 兼容 Chat 模型。
     *
     * @param config 模型配置
     * @param params 扩展参数
     * @return Chat 模型
     */
    private ChatModel buildOpenAiChatModel(AiModelConfig config, ModelExtraParams params) {
        OpenAiChatOptions.Builder options = OpenAiChatOptions.builder()
                .apiKey(decryptApiKey(config))
                .model(config.getModelName());
        if (StringUtils.hasText(config.getBaseUrl())) {
            String base = OpenAiCompatibleBaseUrl.normalize(config.getBaseUrl());
            UrlValidator.validateHttpBaseUrl(base);
            options.baseUrl(base);
        }
        applyOpenAiChatOptions(options, params);
        return OpenAiChatModel.builder()
                .options(options.build())
                .build();
    }

    /**
     * 构建 OpenAI 兼容 Embedding 模型。
     *
     * @param config 模型配置
     * @param params 扩展参数
     * @return Embedding 模型
     */
    private EmbeddingModel buildOpenAiEmbeddingModel(AiModelConfig config, ModelExtraParams params) {
        OpenAiEmbeddingOptions.Builder options = OpenAiEmbeddingOptions.builder()
                .apiKey(decryptApiKey(config))
                .model(config.getModelName());
        if (StringUtils.hasText(config.getBaseUrl())) {
            String base = OpenAiCompatibleBaseUrl.normalize(config.getBaseUrl());
            UrlValidator.validateHttpBaseUrl(base);
            options.baseUrl(base);
        }
        if (params.getDimensions() != null) {
            options.dimensions(params.getDimensions());
        }
        return OpenAiEmbeddingModel.builder()
                .options(options.build())
                .metadataMode(MetadataMode.EMBED)
                .build();
    }

    /**
     * 构建 DashScope Chat 模型。
     *
     * @param config 模型配置
     * @param params 扩展参数
     * @return Chat 模型
     */
    private ChatModel buildDashScopeChatModel(AiModelConfig config, ModelExtraParams params) {
        DashScopeApi api = buildDashScopeApi(config);
        var options = DashScopeChatOptions.builder().model(config.getModelName());
        if (params.getTemperature() != null) {
            options.temperature(params.getTemperature());
        }
        if (params.getMaxTokens() != null) {
            options.maxTokens(params.getMaxTokens());
        }
        if (params.getTopP() != null) {
            options.topP(params.getTopP());
        }
        if (Boolean.TRUE.equals(params.getEnableThinking())) {
            options.enableThinking(true);
        }
        return DashScopeChatModel.builder()
                .dashScopeApi(api)
                .defaultOptions(options.build())
                .build();
    }

    /**
     * 构建 DashScope Embedding 模型。
     *
     * @param config 模型配置
     * @param params 扩展参数
     * @return Embedding 模型
     */
    private EmbeddingModel buildDashScopeEmbeddingModel(AiModelConfig config, ModelExtraParams params) {
        DashScopeApi api = buildDashScopeApi(config);
        DashScopeEmbeddingOptions.Builder options = DashScopeEmbeddingOptions.builder().model(config.getModelName());
        if (params.getDimensions() != null) {
            options.dimensions(params.getDimensions());
        }
        return new DashScopeEmbeddingModel(api, MetadataMode.EMBED, options.build());
    }

    /**
     * 创建 DashScope API 客户端。
     *
     * @param config 模型配置
     * @return DashScopeApi 实例
     */
    private DashScopeApi buildDashScopeApi(AiModelConfig config) {
        UrlValidator.validateHttpBaseUrl(config.getBaseUrl());
        DashScopeApi.Builder builder = DashScopeApi.builder().apiKey(decryptApiKey(config));
        if (StringUtils.hasText(config.getBaseUrl())) {
            builder.baseUrl(config.getBaseUrl());
        }
        return builder.build();
    }

    /**
     * 将扩展参数应用到 OpenAI Chat 选项。
     *
     * @param options 选项构建器
     * @param params  扩展参数
     */
    private void applyOpenAiChatOptions(OpenAiChatOptions.Builder options, ModelExtraParams params) {
        if (params.getTemperature() != null) {
            options.temperature(params.getTemperature());
        }
        if (params.getMaxTokens() != null) {
            options.maxTokens(params.getMaxTokens());
        }
        if (params.getTopP() != null) {
            options.topP(params.getTopP());
        }
    }

    /**
     * 解密模型 API 密钥。
     *
     * @param config 模型配置
     * @return 明文 API Key
     */
    private String decryptApiKey(AiModelConfig config) {
        if (!StringUtils.hasText(config.getApiKeyCipher())) {
            throw new BizException("model apiKey is not configured: " + config.getName());
        }
        return credentialEncryptor.decrypt(config.getApiKeyCipher());
    }
}
