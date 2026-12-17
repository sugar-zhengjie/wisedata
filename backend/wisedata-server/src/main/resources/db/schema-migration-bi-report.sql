CREATE TABLE IF NOT EXISTS bi_report (
    id           BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id   BIGINT NOT NULL,
    session_key  VARCHAR(64),
    question     VARCHAR(512),
    title        VARCHAR(256),
    chart_type   VARCHAR(32),
    chart_json   JSON NOT NULL,
    created_at   DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_bi_report_project (project_id, id),
    KEY idx_bi_report_session (session_key)
);
