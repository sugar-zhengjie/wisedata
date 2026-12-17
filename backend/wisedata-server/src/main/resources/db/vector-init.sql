-- =============================================================================
-- 慧数 WiseData - PostgreSQL Vector Store (pgvector)
-- =============================================================================
-- 用途：向量知识库存储（业务术语、知识文档、数据集 Schema、ETL 节点 Schema）
-- 连接配置：wisedata.pgvector.* （application.yml）
-- 默认库名：wise_data_vector
--
-- 执行方式（需 superuser 或具有 CREATE EXTENSION 权限的账号）：
--   psql -U postgres -d wise_data_vector -f vector-init.sql
--
-- 向量维度说明：
--   默认 1536，与 AiModelRegistry.DEFAULT_EMBEDDING_DIMENSIONS 一致。
--   若 MySQL ai_model_config 中 EMBEDDING 模型的 extra_params.dimensions 不同，
--   请将下方 vector(1536) 改为实际维度后再建表。
--   若 extra_params.vectorTableName 自定义了表名，请同步修改表名与索引名。
--
-- 向量数据来源（MySQL 业务库，通过 API 写入 PG，无需在 PG 再建业务表）：
--   vectorType=BUSINESS_TERM   ← biz_knowledge_term（保存术语时）
--   vectorType=AGENT_DOC       ← agent_knowledge_doc（上传文档分块时）
--   vectorType=TABLE_SCHEMA    ← ds_dataset / ETL 节点输出（reindex 时）
--   vectorType=COLUMN          ← ds_dataset_column / ETL 节点列（reindex 时）
-- =============================================================================

-- 1. 扩展（Spring AI PgVectorStore.initializeSchema 同样会创建）
CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS hstore;

-- 2. Schema（默认 public，与 Spring AI 一致）
CREATE SCHEMA IF NOT EXISTS public;

-- 3. 向量主表（表名 agent_vector_store = AiModelRegistry.DEFAULT_VECTOR_TABLE）
--    结构对齐 Spring AI 1.1.2 PgVectorStore（metadata 使用 jsonb；id 用 PG 内置 gen_random_uuid）
CREATE TABLE IF NOT EXISTS public.agent_vector_store (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    content     text,
    metadata    jsonb,
    embedding   vector(1536)
);

COMMENT ON TABLE public.agent_vector_store IS '慧数 WiseData 统一向量表，按 metadata.vectorType 区分业务类型';
COMMENT ON COLUMN public.agent_vector_store.content IS '向量化文本（术语/文档块/表或字段描述）';
COMMENT ON COLUMN public.agent_vector_store.metadata IS 'JSON 元数据，见下方 metadata 字段说明';
COMMENT ON COLUMN public.agent_vector_store.embedding IS 'Embedding 向量，维度需与 EMBEDDING 模型一致';

-- 4. HNSW 索引（余弦相似度，与默认 PgDistanceType.COSINE_DISTANCE 一致）
CREATE INDEX IF NOT EXISTS agent_vector_store_index
    ON public.agent_vector_store
    USING hnsw (embedding vector_cosine_ops);

-- 5. metadata 常用字段说明（应用写入，非 PG 列）
-- -----------------------------------------------------------------------------
-- 所有向量共用字段：
--   vectorType     : BUSINESS_TERM | AGENT_DOC | TABLE_SCHEMA | COLUMN
--
-- BUSINESS_TERM（业务术语，BusinessKnowledgeService）：
--   businessTermId, agentId, datasetId?, columnName?, tableName?
--
-- AGENT_DOC（知识文档分块，DocumentKnowledgeService）：
--   agentKnowledgeId, agentId
--
-- TABLE_SCHEMA（表级 Schema，SchemaVectorService）：
--   sourceType     : DATASET | ETL_NODE
--   datasetId?     : 正式数据集 ID（sourceType=DATASET）
--   tableName?     : 物理表名
--   flowId?, jobRunId?, nodeId?, nodeKey?  : ETL 节点（sourceType=ETL_NODE）
--
-- COLUMN（字段级 Schema，SchemaVectorService）：
--   同上，另含 columnName
-- -----------------------------------------------------------------------------

-- 6. 可选：metadata 检索辅助索引（数据量大时可取消注释）
-- CREATE INDEX IF NOT EXISTS agent_vector_store_metadata_gin
--     ON public.agent_vector_store
--     USING gin (metadata jsonb_path_ops);

-- =============================================================================
-- 初始化后：在 MySQL 业务库已有数据的情况下，通过 API 灌入向量（非 SQL）
-- =============================================================================
-- 1) 业务术语：POST /api/knowledge/terms（保存时自动向量化）
--    或 POST /api/knowledge/terms/reindex 异步分批重新向量化（平台作业 TERM_REVECTORIZE）
--
-- 2) 知识文档：POST /api/knowledge/docs（上传文件自动分块向量化）
--
-- 3) 数据集 Schema：
--    POST /api/knowledge/schema/reindex?datasetId={id}
--    或在数据集保存/ODS 注册/CSV 导入/同步成功后自动 reindex
--
-- 4) ETL 节点 Schema：ETL 流程节点运行成功后自动 reindexEtlNode（无需手工 SQL）
--
-- 5) 确认 EMBEDDING 模型已配置且 enabled：
--    SELECT id, name, model_type, model_name, extra_params, is_default, enabled
--    FROM wise_data.ai_model_config
--    WHERE model_type = 'EMBEDDING';
-- =============================================================================

-- 7. 验证
-- SELECT extname, extversion FROM pg_extension WHERE extname IN ('vector', 'hstore');
-- \d public.agent_vector_store
-- SELECT vectorType, COUNT(*) FROM (
--   SELECT metadata->>'vectorType' AS vectorType FROM public.agent_vector_store
-- ) t GROUP BY vectorType;
