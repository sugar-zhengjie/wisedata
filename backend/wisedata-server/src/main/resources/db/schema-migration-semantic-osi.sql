-- Semantic OSI: derived datasets, metric dependencies, model runs, metric expression extensions

CREATE TABLE IF NOT EXISTS sem_derived_dataset (
    id                      BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id              BIGINT NOT NULL DEFAULT 1,
    code                    VARCHAR(128) NOT NULL,
    name                    VARCHAR(256) NOT NULL,
    definition_kind         VARCHAR(32) NOT NULL DEFAULT 'STRUCTURED_ETL',
    definition_json         JSON NULL,
    source_refs_json        JSON NULL,
    materialized_dataset_id BIGINT NULL,
    derived_dataset_id      BIGINT NULL COMMENT 'parent derived dataset for layered models',
    origin                  VARCHAR(32) NOT NULL DEFAULT 'MANUAL',
    description             TEXT NULL,
    confidence              DOUBLE NULL,
    version_no              INT NOT NULL DEFAULT 0,
    status                  VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    created_at              DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at              DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_sem_derived_dataset (project_id, code, version_no),
    KEY idx_sem_derived_mat (materialized_dataset_id)
);

CREATE TABLE IF NOT EXISTS sem_metric_dependency (
    id                      BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id              BIGINT NOT NULL DEFAULT 1,
    metric_id               BIGINT NOT NULL,
    depends_on_metric_id    BIGINT NULL,
    depends_on_metric_code  VARCHAR(128) NULL,
    dependency_role         VARCHAR(32) NOT NULL DEFAULT 'INPUT',
    weight                  DOUBLE NULL,
    created_at              DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_sem_metric_dep_metric (project_id, metric_id)
);

CREATE TABLE IF NOT EXISTS sem_model_run (
    id                      BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id              BIGINT NOT NULL DEFAULT 1,
    run_type                VARCHAR(32) NOT NULL,
    scope_ref               VARCHAR(256) NULL,
    status                  VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    summary_json            JSON NULL,
    error_msg               TEXT NULL,
    started_at              DATETIME NULL,
    finished_at             DATETIME NULL,
    created_at              DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_sem_model_run_project (project_id, run_type, created_at)
);

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sem_metric' AND COLUMN_NAME = 'expression_kind');
SET @sql := IF(@col = 0, "ALTER TABLE sem_metric ADD COLUMN expression_kind VARCHAR(32) NOT NULL DEFAULT 'SQL_AGG' AFTER formula", 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sem_metric' AND COLUMN_NAME = 'expression_json');
SET @sql := IF(@col = 0, 'ALTER TABLE sem_metric ADD COLUMN expression_json JSON NULL AFTER expression_kind', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sem_metric' AND COLUMN_NAME = 'derived_dataset_id');
SET @sql := IF(@col = 0, 'ALTER TABLE sem_metric ADD COLUMN derived_dataset_id BIGINT NULL AFTER source_dataset_id', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;