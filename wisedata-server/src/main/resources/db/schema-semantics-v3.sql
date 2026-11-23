-- Unity 语义：自动发现字段 + 发现批次审计（人工维护后再发布）
-- 若列已存在可跳过对应 ALTER 语句

ALTER TABLE sem_metric
    ADD COLUMN description TEXT NULL,
    ADD COLUMN origin VARCHAR(16) NOT NULL DEFAULT 'MANUAL',
    ADD COLUMN confidence DOUBLE NULL,
    ADD COLUMN source_dataset_id BIGINT NULL;

ALTER TABLE sem_dimension
    ADD COLUMN description TEXT NULL,
    ADD COLUMN origin VARCHAR(16) NOT NULL DEFAULT 'MANUAL',
    ADD COLUMN confidence DOUBLE NULL,
    ADD COLUMN source_dataset_id BIGINT NULL;

ALTER TABLE sem_entity
    ADD COLUMN origin VARCHAR(16) NOT NULL DEFAULT 'MANUAL',
    ADD COLUMN confidence DOUBLE NULL,
    ADD COLUMN source_dataset_id BIGINT NULL;

ALTER TABLE sem_binding
    ADD COLUMN status VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    ADD COLUMN origin VARCHAR(16) NOT NULL DEFAULT 'MANUAL',
    ADD COLUMN confidence DOUBLE NULL;

CREATE TABLE IF NOT EXISTS sem_discover_run (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    source_type     VARCHAR(32) NOT NULL COMMENT 'DATASET|VOLUME',
    source_id       BIGINT NOT NULL,
    triggered_by    VARCHAR(128),
    metrics_created INT DEFAULT 0,
    dimensions_created INT DEFAULT 0,
    bindings_created INT DEFAULT 0,
    summary_json    TEXT,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_discover_src (source_type, source_id)
);