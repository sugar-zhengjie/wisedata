-- 对标 DataWorks 建模：指标分型、数仓规划、数据标准、事实维关系

-- sem_metric 扩展
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sem_metric' AND COLUMN_NAME = 'metric_type');
SET @sql := IF(@col = 0, "ALTER TABLE sem_metric ADD COLUMN metric_type VARCHAR(16) NOT NULL DEFAULT 'ATOMIC' AFTER formula", 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sem_metric' AND COLUMN_NAME = 'agg_fn');
SET @sql := IF(@col = 0, 'ALTER TABLE sem_metric ADD COLUMN agg_fn VARCHAR(16) NULL AFTER metric_type', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sem_metric' AND COLUMN_NAME = 'base_metric_id');
SET @sql := IF(@col = 0, 'ALTER TABLE sem_metric ADD COLUMN base_metric_id BIGINT NULL AFTER agg_fn', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sem_metric' AND COLUMN_NAME = 'time_period');
SET @sql := IF(@col = 0, 'ALTER TABLE sem_metric ADD COLUMN time_period VARCHAR(16) NULL AFTER base_metric_id', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sem_metric' AND COLUMN_NAME = 'modifier_json');
SET @sql := IF(@col = 0, 'ALTER TABLE sem_metric ADD COLUMN modifier_json TEXT NULL AFTER time_period', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sem_metric' AND COLUMN_NAME = 'preferred_grain');
SET @sql := IF(@col = 0, 'ALTER TABLE sem_metric ADD COLUMN preferred_grain VARCHAR(16) NULL AFTER modifier_json', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sem_metric' AND COLUMN_NAME = 'unit_code');
SET @sql := IF(@col = 0, 'ALTER TABLE sem_metric ADD COLUMN unit_code VARCHAR(32) NULL AFTER preferred_grain', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sem_metric' AND COLUMN_NAME = 'domain_id');
SET @sql := IF(@col = 0, 'ALTER TABLE sem_metric ADD COLUMN domain_id BIGINT NULL AFTER unit_code', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sem_metric' AND COLUMN_NAME = 'business_process_id');
SET @sql := IF(@col = 0, 'ALTER TABLE sem_metric ADD COLUMN business_process_id BIGINT NULL AFTER domain_id', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS dw_data_domain (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id  BIGINT NOT NULL,
    code        VARCHAR(64) NOT NULL,
    name        VARCHAR(256) NOT NULL,
    owner       VARCHAR(128) NULL,
    description TEXT NULL,
    created_at  DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_dw_domain (project_id, code)
);

CREATE TABLE IF NOT EXISTS dw_business_process (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id  BIGINT NOT NULL,
    domain_id   BIGINT NULL,
    code        VARCHAR(64) NOT NULL,
    name        VARCHAR(256) NOT NULL,
    owner       VARCHAR(128) NULL,
    description TEXT NULL,
    created_at  DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_dw_process (project_id, code),
    KEY idx_dw_process_domain (domain_id)
);

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ds_dataset' AND COLUMN_NAME = 'domain_id');
SET @sql := IF(@col = 0, 'ALTER TABLE ds_dataset ADD COLUMN domain_id BIGINT NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ds_dataset' AND COLUMN_NAME = 'business_process_id');
SET @sql := IF(@col = 0, 'ALTER TABLE ds_dataset ADD COLUMN business_process_id BIGINT NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'etl_flow' AND COLUMN_NAME = 'domain_id');
SET @sql := IF(@col = 0, 'ALTER TABLE etl_flow ADD COLUMN domain_id BIGINT NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS std_unit (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id  BIGINT NOT NULL,
    code        VARCHAR(32) NOT NULL,
    name        VARCHAR(128) NOT NULL,
    scale_factor DOUBLE NOT NULL DEFAULT 1,
    symbol      VARCHAR(16) NULL,
    UNIQUE KEY uk_std_unit (project_id, code)
);

CREATE TABLE IF NOT EXISTS std_code_set (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id  BIGINT NOT NULL,
    code        VARCHAR(64) NOT NULL,
    name        VARCHAR(256) NOT NULL,
    description TEXT NULL,
    UNIQUE KEY uk_std_code_set (project_id, code)
);

CREATE TABLE IF NOT EXISTS std_code_value (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    set_id      BIGINT NOT NULL,
    value_code  VARCHAR(64) NOT NULL,
    value_label VARCHAR(256) NOT NULL,
    sort_order  INT NOT NULL DEFAULT 0,
    enabled     TINYINT(1) NOT NULL DEFAULT 1,
    KEY idx_std_code_val (set_id, sort_order)
);

CREATE TABLE IF NOT EXISTS std_field (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id  BIGINT NOT NULL,
    code        VARCHAR(128) NOT NULL,
    name        VARCHAR(256) NOT NULL,
    data_type   VARCHAR(32) NULL,
    max_length  INT NULL,
    pii_level   VARCHAR(16) NULL,
    definition  TEXT NULL,
    UNIQUE KEY uk_std_field (project_id, code)
);

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ds_dataset_column' AND COLUMN_NAME = 'std_field_id');
SET @sql := IF(@col = 0, 'ALTER TABLE ds_dataset_column ADD COLUMN std_field_id BIGINT NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ds_dataset_column' AND COLUMN_NAME = 'std_code_set_id');
SET @sql := IF(@col = 0, 'ALTER TABLE ds_dataset_column ADD COLUMN std_code_set_id BIGINT NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS sem_fact (
    id                  BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id          BIGINT NOT NULL,
    fact_dataset_id     BIGINT NOT NULL,
    grain_description   VARCHAR(512) NULL,
    created_at          DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_sem_fact_ds (project_id, fact_dataset_id)
);

CREATE TABLE IF NOT EXISTS sem_fact_dim_rel (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    fact_id         BIGINT NOT NULL,
    dim_dataset_id  BIGINT NOT NULL,
    join_keys_json  TEXT NOT NULL,
    role_name       VARCHAR(64) NULL,
    KEY idx_sem_fact_dim (fact_id)
);

INSERT INTO harness_eval_golden (case_code, agent_type, user_prompt, expected_reply, min_similarity) VALUES
('analytics.derived_metric', 'ANALYTICS', '按已发布派生指标查销售额', '销售额', 0.35)
ON DUPLICATE KEY UPDATE enabled = 1;