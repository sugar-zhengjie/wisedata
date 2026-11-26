-- Harness eval v2: token usage audit + golden set semantic fidelity

CREATE TABLE IF NOT EXISTS harness_token_usage (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    agent_run_id    BIGINT,
    session_id      VARCHAR(64),
    principal_id    VARCHAR(128),
    model_config_id BIGINT,
    prompt_tokens   INT DEFAULT 0,
    completion_tokens INT DEFAULT 0,
    total_tokens    INT DEFAULT 0,
    source          VARCHAR(32) DEFAULT 'ESTIMATE' COMMENT 'API or ESTIMATE',
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_token_run (agent_run_id)
);

CREATE TABLE IF NOT EXISTS harness_eval_golden (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    case_code       VARCHAR(128) NOT NULL,
    agent_type      VARCHAR(32) NOT NULL,
    user_prompt     TEXT NOT NULL,
    expected_reply  TEXT NOT NULL,
    min_similarity  DOUBLE DEFAULT 0.75,
    enabled         TINYINT(1) DEFAULT 1,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_golden_code (case_code)
);

CREATE TABLE IF NOT EXISTS harness_eval_golden_run (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    golden_id       BIGINT NOT NULL,
    actual_reply    TEXT,
    similarity      DOUBLE,
    passed          TINYINT(1),
    ran_at          DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_golden_run (golden_id)
);

INSERT INTO harness_eval_golden (case_code, agent_type, user_prompt, expected_reply, min_similarity) VALUES
('analytics.trend', 'ANALYTICS', '销售趋势', '预览', 0.5),
('etl.flow', 'ETL', 'etl 流程', 'ETL', 0.5),
('governance.pending', 'GOVERNANCE', '治理审批', '审批', 0.5)
ON DUPLICATE KEY UPDATE
    agent_type = VALUES(agent_type),
    user_prompt = VALUES(user_prompt),
    expected_reply = VALUES(expected_reply),
    min_similarity = VALUES(min_similarity),
    enabled = 1;