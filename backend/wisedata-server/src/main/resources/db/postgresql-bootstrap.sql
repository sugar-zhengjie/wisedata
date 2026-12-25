-- =============================================================================
-- 慧数 WiseData — PostgreSQL 向量库 wise_data_vector 一键引导（v1.0）
-- MySQL 请先执行：mysql-wise_data-bootstrap.sql、mysql-wise_data_dw-bootstrap.sql
-- =============================================================================
-- 前置：PostgreSQL 16 + pgvector（推荐镜像 pgvector/pgvector:pg16）。
--
-- 1. 建库（shell，非本文件）：
--      createdb -U postgres wise_data_vector
-- 2. 在【本目录】执行：
--      psql -U postgres -d wise_data_vector -f postgresql-bootstrap.sql
--
-- 连接配置：wisedata.pgvector.*（application.yml）
-- =============================================================================

-- 扩展（Spring AI PgVectorStore.initializeSchema 同样会创建）
CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS hstore;

CREATE SCHEMA IF NOT EXISTS public;

CREATE TABLE IF NOT EXISTS public.agent_vector_store (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    content     text,
    metadata    jsonb,
    embedding   vector(1536)
);

COMMENT ON TABLE public.agent_vector_store IS '慧数 WiseData 统一向量表，按 metadata.vectorType 区分业务类型';
COMMENT ON COLUMN public.agent_vector_store.content IS '向量化文本（术语/文档块/表或字段描述）';
COMMENT ON COLUMN public.agent_vector_store.metadata IS 'JSON 元数据，见应用文档 metadata 字段说明';
COMMENT ON COLUMN public.agent_vector_store.embedding IS 'Embedding 向量，维度需与 EMBEDDING 模型一致（默认 1536）';

CREATE INDEX IF NOT EXISTS agent_vector_store_index
    ON public.agent_vector_store
    USING hnsw (embedding vector_cosine_ops);

-- 向量灌入通过 API（术语保存、/knowledge/schema/reindex 等），见 docs/DATABASE.md