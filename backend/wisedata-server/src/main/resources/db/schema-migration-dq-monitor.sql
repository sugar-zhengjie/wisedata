-- 数据质量监控：任务、结构化规则、告警订阅、执行记录

CREATE TABLE IF NOT EXISTS dq_monitor (
    id                BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id        BIGINT NOT NULL,
    name              VARCHAR(256) NOT NULL,
    dataset_id        BIGINT NOT NULL,
    data_scope        VARCHAR(32) NOT NULL DEFAULT 'FULL' COMMENT 'FULL|PARTITION',
    partition_column  VARCHAR(128) NULL,
    trigger_mode      VARCHAR(32) NOT NULL DEFAULT 'MANUAL' COMMENT 'MANUAL|AFTER_ETL',
    flow_id           BIGINT NULL,
    enabled           TINYINT(1) NOT NULL DEFAULT 1,
    created_at        DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at        DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_dq_monitor_ds (project_id, dataset_id)
);

CREATE TABLE IF NOT EXISTS dq_check (
    id             BIGINT PRIMARY KEY AUTO_INCREMENT,
    monitor_id     BIGINT NOT NULL,
    name           VARCHAR(256) NOT NULL,
    rule_type      VARCHAR(32) NOT NULL,
    column_name    VARCHAR(128) NULL,
    severity       VARCHAR(16) NOT NULL DEFAULT 'WEAK' COMMENT 'STRONG|WEAK',
    threshold      DOUBLE NULL,
    min_value      DOUBLE NULL,
    max_value      DOUBLE NULL,
    enum_values    VARCHAR(1024) NULL,
    max_lag_hours  INT NULL,
    enabled        TINYINT(1) NOT NULL DEFAULT 1,
    created_at     DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_dq_check_monitor (monitor_id)
);

CREATE TABLE IF NOT EXISTS dq_alert_sub (
    id               BIGINT PRIMARY KEY AUTO_INCREMENT,
    monitor_id       BIGINT NOT NULL,
    subscriber_role  VARCHAR(32) NOT NULL COMMENT 'TABLE_OWNER|TASK_OWNER|CUSTOM',
    channel          VARCHAR(32) NOT NULL COMMENT 'IN_APP|EMAIL|WEBHOOK|WECOM',
    target           VARCHAR(512) NOT NULL,
    created_at       DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_dq_alert_monitor (monitor_id)
);

CREATE TABLE IF NOT EXISTS dq_check_run (
    id            BIGINT PRIMARY KEY AUTO_INCREMENT,
    monitor_id    BIGINT NOT NULL,
    check_id      BIGINT NOT NULL,
    status        VARCHAR(32) NOT NULL,
    metric_value  DOUBLE NULL,
    detail        VARCHAR(1024) NULL,
    severity      VARCHAR(16) NULL,
    alert_sent    TINYINT(1) DEFAULT 0,
    blocked_etl   TINYINT(1) DEFAULT 0,
    created_at    DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_dq_check_run (monitor_id, check_id)
);
