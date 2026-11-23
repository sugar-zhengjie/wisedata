-- 多项目 + 数仓分层扩展 + 知识分片（RAG BM25）
-- 执行顺序：在 schema.sql、schema-semantic.sql 之后

CREATE TABLE IF NOT EXISTS platform_project (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    code            VARCHAR(64)  NOT NULL,
    name            VARCHAR(256) NOT NULL,
    remark          VARCHAR(512),
    enabled         TINYINT(1) DEFAULT 1,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_project_code (code)
);

INSERT INTO platform_project (id, code, name, remark, enabled)
SELECT 1, 'default', '默认项目', '历史数据回填', 1
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM platform_project WHERE id = 1);

-- ds_dataset
ALTER TABLE ds_dataset
    ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;
ALTER TABLE ds_dataset DROP INDEX uk_dataset_code;
ALTER TABLE ds_dataset ADD UNIQUE KEY uk_dataset_project_code (project_id, code);
ALTER TABLE ds_dataset ADD KEY idx_dataset_project (project_id);

-- etl_flow
ALTER TABLE etl_flow
    ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id,
    ADD COLUMN status VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    ADD COLUMN submitted_by VARCHAR(128),
    ADD COLUMN approved_by VARCHAR(128),
    ADD COLUMN approved_at DATETIME,
    ADD COLUMN logic_graph_hash VARCHAR(64);
ALTER TABLE etl_flow ADD KEY idx_flow_project (project_id);

-- etl_flow_node
ALTER TABLE etl_flow_node
    ADD COLUMN target_layer VARCHAR(32) NULL COMMENT 'ODS/DWD/DWS/DIM/ADS',
    ADD COLUMN output_dataset_code VARCHAR(128) NULL,
    ADD COLUMN output_dataset_id BIGINT NULL;

-- knowledge_chunk（混合 RAG / BM25）
CREATE TABLE IF NOT EXISTS knowledge_chunk (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id      BIGINT NOT NULL DEFAULT 1,
    vector_type     VARCHAR(32) NOT NULL,
    source_type     VARCHAR(32) NOT NULL,
    source_id       BIGINT NOT NULL,
    chunk_no        INT NOT NULL DEFAULT 0,
    content         TEXT NOT NULL,
    summary         VARCHAR(1024) NOT NULL,
    content_hash    VARCHAR(64),
    metadata_json   JSON,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_kc_project (project_id),
    KEY idx_kc_source (source_type, source_id),
    FULLTEXT KEY ft_kc_summary_content (summary, content)
);

-- 语义表 project 作用域（渐进）
ALTER TABLE sem_metric ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;
ALTER TABLE sem_dimension ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;
ALTER TABLE sem_entity ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;