package com.wisedata.core.model;



import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.ModelType;

import com.wisedata.common.exception.BizException;

import com.wisedata.common.util.CredentialEncryptor;

import com.wisedata.common.util.OpenAiCompatibleBaseUrl;
import com.wisedata.common.util.SqlIdentifierValidator;
import com.wisedata.common.enums.ModelProvider;

import com.wisedata.core.entity.AiModelConfig;

import com.wisedata.core.mapper.AiModelConfigMapper;

import com.wisedata.core.model.dto.ModelConfigRequest;

import com.wisedata.core.model.dto.ModelExtraParams;

import com.wisedata.core.vector.PgVectorJdbcProvider;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import lombok.RequiredArgsConstructor;

import org.springframework.ai.chat.model.ChatModel;

import org.springframework.ai.embedding.EmbeddingModel;

import org.springframework.ai.vectorstore.VectorStore;

import org.springframework.ai.vectorstore.pgvector.PgVectorStore;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Transactional;

import org.springframework.transaction.support.TransactionSynchronization;

import org.springframework.transaction.support.TransactionSynchronizationManager;

import org.springframework.util.StringUtils;



import java.time.LocalDateTime;

import java.util.List;

import java.util.Map;

import java.util.Optional;

import java.util.concurrent.ConcurrentHashMap;



/**
 * AI 模型配置注册中心，管理 Chat/Embedding/VectorStore 实例与缓存。
 */
@Service

@RequiredArgsConstructor

public class AiModelRegistry {



    private static final int DEFAULT_EMBEDDING_DIMENSIONS = 1536;

    private static final String DEFAULT_VECTOR_TABLE = "agent_vector_store";



    private final AiModelConfigMapper modelConfigMapper;

    private final CredentialEncryptor credentialEncryptor;

    private final AiModelFactory aiModelFactory;

    private final ModelParamsParser modelParamsParser;

    private final PgVectorJdbcProvider pgVectorJdbcProvider;



    private final Map<Long, ChatModel> chatCache = new ConcurrentHashMap<>();

    private final Map<Long, EmbeddingModel> embeddingCache = new ConcurrentHashMap<>();

    private final Map<Long, VectorStore> vectorStoreCache = new ConcurrentHashMap<>();



    /**
     * 查询全部模型配置。
     *
     * @return 配置列表，按 ID 降序
     */
    public List<AiModelConfig> list() {
        long projectId = ProjectContextHolder.requireProjectId();
        return modelConfigMapper.selectList(new LambdaQueryWrapper<AiModelConfig>()
                .eq(AiModelConfig::getProjectId, projectId)
                .orderByDesc(AiModelConfig::getId));
    }

    /**
     * 将库存密文解成明文写入 {@code apiKey}，供配置接口回显。
     *
     * @param model 模型配置，可为 null
     * @return 同一对象
     */
    public AiModelConfig revealApiKey(AiModelConfig model) {
        if (model == null) {
            return null;
        }
        if (StringUtils.hasText(model.getApiKeyCipher())) {
            model.setApiKey(credentialEncryptor.decrypt(model.getApiKeyCipher()));
        }
        return model;
    }



    /**
     * 获取指定类型的默认启用模型配置。
     *
     * @param type 模型类型
     * @return 默认模型配置
     */
    public Optional<AiModelConfig> findDefaultConfig(ModelType type) {
        try {
            return Optional.of(getDefault(type));
        } catch (BizException ignored) {
            return Optional.empty();
        }
    }

    public AiModelConfig getDefault(ModelType type) {
        long projectId = ProjectContextHolder.requireProjectId();
        AiModelConfig config = resolveDefaultForProject(projectId, type);
        if (config == null && projectId != ProjectContextHolder.DEFAULT_PROJECT_ID) {
            config = resolveDefaultForProject(ProjectContextHolder.DEFAULT_PROJECT_ID, type);
        }
        if (config == null) {
            throw new BizException("no enabled model config for type: " + type
                    + " in project " + projectId + ", please configure via 模型配置");
        }
        return config;
    }

    private AiModelConfig resolveDefaultForProject(long projectId, ModelType type) {
        AiModelConfig config = modelConfigMapper.selectOne(new LambdaQueryWrapper<AiModelConfig>()
                .eq(AiModelConfig::getProjectId, projectId)
                .eq(AiModelConfig::getModelType, type.name())
                .eq(AiModelConfig::getIsDefault, true)
                .eq(AiModelConfig::getEnabled, true)
                .orderByDesc(AiModelConfig::getId)
                .last("LIMIT 1"));
        if (config == null) {
            config = modelConfigMapper.selectOne(new LambdaQueryWrapper<AiModelConfig>()
                    .eq(AiModelConfig::getProjectId, projectId)
                    .eq(AiModelConfig::getModelType, type.name())
                    .eq(AiModelConfig::getEnabled, true)
                    .orderByDesc(AiModelConfig::getId)
                    .last("LIMIT 1"));
        }
        return config;
    }



    /**
     * 保存或更新模型配置，并处理默认模型互斥。
     *
     * @param request 模型配置请求
     * @return 保存后的配置
     */
    @Transactional

    public AiModelConfig save(ModelConfigRequest request) {

        ModelType modelType = ModelType.from(request.getModelType());

        com.wisedata.common.enums.ModelProvider.from(request.getProvider());



        long projectId = ProjectContextHolder.requireProjectId();

        AiModelConfig entity = new AiModelConfig();

        entity.setId(request.getId());

        entity.setProjectId(projectId);

        entity.setName(request.getName());

        entity.setModelType(modelType.name());

        entity.setProvider(request.getProvider());

        entity.setBaseUrl(normalizeBaseUrlOnSave(request.getProvider(), request.getBaseUrl()));

        entity.setModelName(request.getModelName());

        entity.setIsDefault(request.getIsDefault());

        entity.setEnabled(request.getEnabled());

        entity.setUpdatedAt(LocalDateTime.now());



        if (entity.getId() == null) {

            if (request.getApiKey() == null || request.getApiKey().isBlank()) {

                throw new BizException("apiKey required for new model");

            }

            entity.setExtraParams(modelParamsParser.serialize(request.getExtraParams()));

            entity.setApiKeyCipher(credentialEncryptor.encrypt(request.getApiKey()));

            entity.setCreatedAt(LocalDateTime.now());

            modelConfigMapper.insert(entity);

        } else {

            AiModelConfig existing = modelConfigMapper.selectById(entity.getId());

            if (existing == null) {

                throw new BizException("model config not found: " + entity.getId());

            }

            assertProjectScope(existing.getProjectId(), projectId);

            entity.setProjectId(existing.getProjectId());

            if (request.getApiKey() == null || request.getApiKey().isBlank()) {

                entity.setApiKeyCipher(existing.getApiKeyCipher());

            } else {

                entity.setApiKeyCipher(credentialEncryptor.encrypt(request.getApiKey()));

            }

            entity.setExtraParams(modelParamsParser.merge(existing.getExtraParams(), request.getExtraParams()));

            modelConfigMapper.updateById(entity);

        }



        if (Boolean.TRUE.equals(request.getIsDefault())) {

            modelConfigMapper.selectList(new LambdaQueryWrapper<AiModelConfig>()
                            .eq(AiModelConfig::getProjectId, entity.getProjectId())
                            .eq(AiModelConfig::getModelType, modelType.name()))

                    .forEach(c -> {

                        if (!c.getId().equals(entity.getId())) {

                            c.setIsDefault(false);

                            modelConfigMapper.updateById(c);

                        }

                    });

        }

        scheduleCacheClear();

        return entity;

    }



    /**
     * 删除模型配置，不允许删除某类型最后一个启用模型。
     *
     * @param id 配置 ID
     */
    public void delete(Long id) {

        AiModelConfig existing = modelConfigMapper.selectById(id);

        if (existing == null) {

            throw new BizException("model config not found");

        }

        assertProjectScope(existing.getProjectId(), ProjectContextHolder.requireProjectId());

        long enabledCount = modelConfigMapper.selectCount(new LambdaQueryWrapper<AiModelConfig>()
                .eq(AiModelConfig::getProjectId, existing.getProjectId())
                .eq(AiModelConfig::getModelType, existing.getModelType())
                .eq(AiModelConfig::getEnabled, true));

        if (enabledCount <= 1 && Boolean.TRUE.equals(existing.getEnabled())) {

            throw new BizException("cannot delete the last enabled model for type: " + existing.getModelType());

        }

        modelConfigMapper.deleteById(id);

        clearCaches();

        chatCache.remove(id);

        embeddingCache.remove(id);

    }



    /**
     * 获取默认 Chat 模型（带缓存）。
     *
     * @return Chat 模型实例
     */
    public ChatModel getChatModel() {

        AiModelConfig config = getDefault(ModelType.CHAT);

        return chatCache.computeIfAbsent(config.getId(), id -> aiModelFactory.buildChatModel(config));

    }

    /**
     * Rerank 使用 RERANK 模型；未配置时退回默认 CHAT。
     */
    public Optional<ChatModel> getRerankChatModelOptional() {
        return findDefaultConfig(ModelType.RERANK)
                .or(() -> findDefaultConfig(ModelType.CHAT))
                .map(c -> chatCache.computeIfAbsent(c.getId(), id -> aiModelFactory.buildChatModel(c)));
    }



    /**
     * 按配置 ID 获取 Chat 模型（带缓存）。
     *
     * @param configId 配置 ID
     * @return Chat 模型实例
     */
    public ChatModel getChatModel(Long configId) {

        AiModelConfig config = requireEnabledModel(configId, ModelType.CHAT);

        return chatCache.computeIfAbsent(config.getId(), id -> aiModelFactory.buildChatModel(config));

    }



    /**
     * 获取默认 Embedding 模型（带缓存）。
     *
     * @return Embedding 模型实例
     */
    public EmbeddingModel getEmbeddingModel() {

        AiModelConfig config = getDefault(ModelType.EMBEDDING);

        return embeddingCache.computeIfAbsent(config.getId(), id -> aiModelFactory.buildEmbeddingModel(config));

    }



    /**
     * 获取向量存储实例（懒初始化单例）。
     *
     * @return VectorStore 实例
     */
    public VectorStore getVectorStore() {
        AiModelConfig embeddingConfig = getDefault(ModelType.EMBEDDING);
        return vectorStoreCache.computeIfAbsent(embeddingConfig.getId(),
                id -> buildVectorStore(embeddingConfig));
    }



    /**
     * 校验模型存在、已启用且类型匹配。
     *
     * @param configId     配置 ID
     * @param expectedType 期望的模型类型
     * @return 模型配置
     */
    private AiModelConfig requireEnabledModel(Long configId, ModelType expectedType) {

        AiModelConfig config = modelConfigMapper.selectById(configId);

        if (config == null) {

            throw new BizException("model config not found");

        }

        if (!Boolean.TRUE.equals(config.getEnabled())) {

            throw new BizException("model config is disabled");

        }

        if (!expectedType.name().equals(config.getModelType())) {

            throw new BizException("model config type mismatch, expected " + expectedType);

        }

        return config;

    }



    /**
     * 构建 PgVector 向量存储。
     *
     * @return VectorStore 实例
     */
    private VectorStore buildVectorStore(AiModelConfig embeddingConfig) {

        ModelExtraParams params = modelParamsParser.parse(embeddingConfig.getExtraParams());

        int dimensions = params.getDimensions() != null ? params.getDimensions() : DEFAULT_EMBEDDING_DIMENSIONS;

        String tableName = StringUtils.hasText(params.getVectorTableName())

                ? params.getVectorTableName()

                : DEFAULT_VECTOR_TABLE;

        SqlIdentifierValidator.validateTableName(tableName);

        EmbeddingModel embedding = embeddingCache.computeIfAbsent(embeddingConfig.getId(),
                id -> aiModelFactory.buildEmbeddingModel(embeddingConfig));
        return PgVectorStore.builder(pgVectorJdbcProvider.getJdbcTemplate(), embedding)

                .dimensions(dimensions)

                .vectorTableName(tableName)

                .initializeSchema(true)

                .build();

    }



    /**
     * 在事务提交后清除模型缓存，无事务时立即清除。
     */
    private void scheduleCacheClear() {

        if (TransactionSynchronizationManager.isSynchronizationActive()) {

            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {

                @Override

                public void afterCommit() {

                    clearCaches();

                }

            });

        } else {

            clearCaches();

        }

    }



    /**
     * 清空 Chat、Embedding 与 VectorStore 缓存。
     */
    private void clearCaches() {

        chatCache.clear();

        embeddingCache.clear();

        vectorStoreCache.clear();

    }

    private static void assertProjectScope(Long configProjectId, long currentProjectId) {
        if (configProjectId != null && !configProjectId.equals(currentProjectId)) {
            throw new BizException("模型配置不属于当前项目");
        }
    }

    private static String normalizeBaseUrlOnSave(String provider, String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) {
            return baseUrl;
        }
        if (provider == null) {
            return baseUrl.trim();
        }
        try {
            if (ModelProvider.from(provider) == ModelProvider.OPENAI) {
                return OpenAiCompatibleBaseUrl.normalize(baseUrl);
            }
        } catch (BizException ignored) {
            // 保存前已校验 provider
        }
        return baseUrl.trim();
    }

}

