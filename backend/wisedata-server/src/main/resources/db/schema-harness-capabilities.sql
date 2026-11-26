-- Harness: knowledge, memory, context, eval, guardrails

CREATE TABLE IF NOT EXISTS harness_sop (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    code            VARCHAR(128) NOT NULL,
    title           VARCHAR(256) NOT NULL,
    category        VARCHAR(64) NOT NULL DEFAULT 'SOP',
    content         TEXT NOT NULL,
  line_of_business VARCHAR(64) COMMENT 'engineering, analytics, governance',
    enabled         TINYINT(1) DEFAULT 1,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_harness_sop_code (code)
);

CREATE TABLE IF NOT EXISTS harness_agent_memory (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    principal_id    VARCHAR(128) NOT NULL,
    memory_key      VARCHAR(128) NOT NULL,
    memory_value    TEXT NOT NULL,
    source_session  VARCHAR(64),
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_memory_principal_key (principal_id, memory_key)
);

CREATE TABLE IF NOT EXISTS harness_session_principal (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    session_key     VARCHAR(64) NOT NULL,
    principal_id    VARCHAR(128) NOT NULL,
    display_name    VARCHAR(256),
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_sess_principal (session_key)
);

CREATE TABLE IF NOT EXISTS harness_agent_run (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    session_id      VARCHAR(64),
    principal_id    VARCHAR(128),
    agent_type      VARCHAR(32),
    intent_confidence DOUBLE,
    success         TINYINT(1) DEFAULT 1,
    input_guardrail   VARCHAR(32) DEFAULT 'PASS',
    output_guardrail VARCHAR(32) DEFAULT 'PASS',
    prompt_tokens   INT DEFAULT 0,
    completion_tokens INT DEFAULT 0,
    error_msg       VARCHAR(1024),
    duration_ms     BIGINT,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_agent_run_session (session_id),
    KEY idx_agent_run_principal (principal_id)
);

CREATE TABLE IF NOT EXISTS harness_guardrail_event (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    session_id      VARCHAR(64),
    direction       VARCHAR(16) NOT NULL COMMENT 'INPUT, OUTPUT',
    rule_id         VARCHAR(64) NOT NULL,
    severity        VARCHAR(16) NOT NULL,
    detail          TEXT,
    blocked         TINYINT(1) DEFAULT 0,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO harness_sop (code, title, category, line_of_business, content) VALUES
('sop.etl.preview', 'ETL 预览作业', 'SOP', 'engineering', '执行 ETL 前必须先用预览模式验证节点输出不超过100行，确认 schema 后再全量运行。'),
('sop.analytics.readonly', '问数只读', 'SOP', 'analytics', '问数 Agent 仅允许只读查询；写操作须走 ETL 或治理审批后的语义发布。'),
('sop.governance.publish', '语义发布', 'SOP', 'governance', '指标/本体变更须提交治理审批，通过后状态为 PUBLISHED 方可被问数引用。'),
('sop.analytics.sql-toolkit', '语义 SQL 只读', 'SOP', 'analytics', '问数先生成 Unity 语义 SQL，再经 SqlSafetyChecker 与 PolicyEngine 校验后只读执行；禁止 DML/DDL。'),
('sop.analytics.profile', '数据画像', 'SOP', 'analytics', '分析前先 describeDataset：样本空值率、distinct、数值 min/max，再给图表与透视。'),
('sop.analytics.pivot', '透视汇总', 'SOP', 'analytics', '用户含「按/分组/透视/汇总」时，用 analytics.pivotDataset 在样本上聚合后再出图。')
ON DUPLICATE KEY UPDATE
    title = VALUES(title),
    category = VALUES(category),
    line_of_business = VALUES(line_of_business),
    content = VALUES(content),
    enabled = 1,
    updated_at = CURRENT_TIMESTAMP;