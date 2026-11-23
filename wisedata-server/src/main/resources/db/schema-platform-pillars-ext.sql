-- 平台四大能力扩展表：数据质量 + 人工确认（Harness 安全）

CREATE TABLE IF NOT EXISTS dq_rule (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    code            VARCHAR(128) NOT NULL,
    name            VARCHAR(256) NOT NULL,
    yaml_body       MEDIUMTEXT NOT NULL,
    enabled         TINYINT(1) NOT NULL DEFAULT 1,
    etl_gate        TINYINT(1) NOT NULL DEFAULT 0,
    dataset_id      BIGINT,
    flow_id         BIGINT,
    alert_channels  VARCHAR(512),
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_dq_rule_code (code)
);

CREATE TABLE IF NOT EXISTS dq_rule_run (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    rule_id         BIGINT NOT NULL,
    status          VARCHAR(32) NOT NULL,
    metric_value    DOUBLE,
    threshold       DOUBLE,
    detail_json     TEXT,
    blocked_etl     TINYINT(1) DEFAULT 0,
    alert_sent      TINYINT(1) DEFAULT 0,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_dq_run_rule (rule_id)
);

CREATE TABLE IF NOT EXISTS dq_anomaly_profile (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    dataset_id      BIGINT NOT NULL,
    schema_hash     VARCHAR(64),
    auto_learn      TINYINT(1) NOT NULL DEFAULT 1,
    enabled         TINYINT(1) NOT NULL DEFAULT 1,
    baseline_json   MEDIUMTEXT,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_dq_anomaly_ds (dataset_id)
);

CREATE TABLE IF NOT EXISTS dq_profile_run (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    dataset_id      BIGINT NOT NULL,
    mode            VARCHAR(32) NOT NULL COMMENT 'SNAPSHOT|TIME_SERIES|INFERENCE',
    drift_metrics   VARCHAR(256),
    psi             DOUBLE,
    ks              DOUBLE,
    detail_json     TEXT,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_dq_profile_ds (dataset_id)
);

CREATE TABLE IF NOT EXISTS harness_human_confirm (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    session_id      VARCHAR(128) NOT NULL,
    principal_id    VARCHAR(128),
    risk_summary    TEXT,
    payload_json    TEXT,
    status          VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    decided_at      DATETIME,
    KEY idx_h_confirm_session (session_id, status)
);