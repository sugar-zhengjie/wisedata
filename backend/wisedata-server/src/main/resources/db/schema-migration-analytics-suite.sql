-- 可刷新报表、看板、已验证问法、行级策略。列已存在时跳过。

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_report' AND COLUMN_NAME = 'dataset_id');
SET @sql := IF(@col = 0, 'ALTER TABLE bi_report ADD COLUMN dataset_id BIGINT NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_report' AND COLUMN_NAME = 'query_json');
SET @sql := IF(@col = 0, 'ALTER TABLE bi_report ADD COLUMN query_json JSON NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_report' AND COLUMN_NAME = 'sql_text');
SET @sql := IF(@col = 0, 'ALTER TABLE bi_report ADD COLUMN sql_text MEDIUMTEXT NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_report' AND COLUMN_NAME = 'narrative');
SET @sql := IF(@col = 0, 'ALTER TABLE bi_report ADD COLUMN narrative TEXT NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_report' AND COLUMN_NAME = 'refreshed_at');
SET @sql := IF(@col = 0, 'ALTER TABLE bi_report ADD COLUMN refreshed_at DATETIME NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_report' AND COLUMN_NAME = 'cron_expr');
SET @sql := IF(@col = 0, 'ALTER TABLE bi_report ADD COLUMN cron_expr VARCHAR(64) NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_report' AND COLUMN_NAME = 'timezone');
SET @sql := IF(@col = 0, 'ALTER TABLE bi_report ADD COLUMN timezone VARCHAR(64) NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_report' AND COLUMN_NAME = 'next_run_at');
SET @sql := IF(@col = 0, 'ALTER TABLE bi_report ADD COLUMN next_run_at DATETIME NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS bi_verified_query (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id  BIGINT NOT NULL,
    question    VARCHAR(512) NOT NULL,
    query_json  JSON NOT NULL,
    created_at  DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_bi_verified_project (project_id, id)
);

CREATE TABLE IF NOT EXISTS bi_row_policy (
    id           BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id   BIGINT NOT NULL,
    dataset_id   BIGINT NOT NULL,
    role_code    VARCHAR(32) NOT NULL,
    column_name  VARCHAR(64) NOT NULL,
    op           VARCHAR(16) NOT NULL,
    value_text   VARCHAR(200) NOT NULL,
    created_at   DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_bi_row_policy (project_id, dataset_id, role_code)
);

CREATE TABLE IF NOT EXISTS bi_dashboard (
    id           BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id   BIGINT NOT NULL,
    title        VARCHAR(256) NOT NULL,
    filters_json JSON NULL,
    cron_expr    VARCHAR(64) NULL,
    timezone     VARCHAR(64) NULL,
    next_run_at  DATETIME NULL,
    created_at   DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_bi_dashboard_project (project_id, id)
);

CREATE TABLE IF NOT EXISTS bi_dashboard_item (
    id           BIGINT PRIMARY KEY AUTO_INCREMENT,
    dashboard_id BIGINT NOT NULL,
    report_id    BIGINT NOT NULL,
    row_index    INT NOT NULL DEFAULT 0,
    col_index    INT NOT NULL DEFAULT 0,
    col_span     INT NOT NULL DEFAULT 12,
    chart_type   VARCHAR(32) NULL,
    chart_json   JSON NULL,
    narrative    TEXT NULL,
    refreshed_at DATETIME NULL,
    KEY idx_bi_dashboard_item (dashboard_id, row_index, col_index)
);
