-- =============================================================================
-- WiseData v1.0 incremental migrations (wise_data)
-- Fresh install: mysql-wise_data-bootstrap.sql already includes this file.
-- Brownfield: mysql -u root -p wise_data < schema-migrations-v1.0.sql
-- =============================================================================

-- --- schema-migration-column-alias.sql ---
-- 鍘嗗彶搴撹ˉ鍒楋細鍏ㄦ柊瀹夎鏃?schema.sql 宸插惈 column_alias锛屾湰鑴氭湰鑷姩璺宠繃銆?
-- Run against business database (wise_data).

SET @col_exists := (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'ds_dataset_column'
      AND COLUMN_NAME = 'column_alias'
);

SET @ddl := IF(
    @col_exists = 0,
    'ALTER TABLE ds_dataset_column ADD COLUMN column_alias VARCHAR(256) NULL COMMENT ''import/display column name'' AFTER column_name',
    'SELECT ''column_alias already exists'' AS migration_status'
);

PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- --- schema-migration-etl-flow-session.sql ---
-- 鍏宠仈 ETL 鑽夋涓?Buddy 浼氳瘽锛岀敤浜?FULL 璺戝畬鍚庤嚜鍔ㄧ画璺戦棶鏁?
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'etl_flow'
      AND COLUMN_NAME = 'source_session_key'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE etl_flow ADD COLUMN source_session_key VARCHAR(64) NULL COMMENT ''鍙戣捣闂暟瑙勫垝鐨勪細璇?Key'' AFTER description',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- --- schema-migration-etl-flow-chat.sql ---
-- etl_flow.chat_session_key锛圗TL 鐢诲竷 AI 瀵硅瘽锛?
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'etl_flow'
      AND COLUMN_NAME = 'chat_session_key'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE etl_flow ADD COLUMN chat_session_key VARCHAR(64) NULL COMMENT ''ETL 娴佺▼ AI 瀵硅瘽浼氳瘽 Key'' AFTER source_session_key',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- --- schema-migration-etl-preview-cache.sql ---
-- ETL 棰勮缂撳瓨锛歫ob_run 璁板綍閫昏緫鎸囩汗
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'etl_job_run' AND COLUMN_NAME = 'logic_graph_hash');
SET @sql := IF(@col = 0,
    'ALTER TABLE etl_job_run ADD COLUMN logic_graph_hash VARCHAR(32) NULL COMMENT ''棰勮鏃舵祦绋嬮€昏緫鎸囩汗'' AFTER created_at',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'etl_job_run' AND COLUMN_NAME = 'node_logic_hashes_json');
SET @sql := IF(@col = 0,
    'ALTER TABLE etl_job_run ADD COLUMN node_logic_hashes_json JSON NULL COMMENT ''鍚?nodeKey 閫昏緫鎸囩汗'' AFTER logic_graph_hash',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- --- schema-migration-etl-node-run-log.sql ---
-- 鑺傜偣鎵ц鎽樿 run_log锛堝彲閲嶅鎵ц锛?SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'etl_node_run' AND COLUMN_NAME = 'run_log');
SET @sql := IF(@col = 0,
    'ALTER TABLE etl_node_run ADD COLUMN run_log TEXT COMMENT ''鑺傜偣鎵ц鎽樿锛堟垚鍔熴€佸鐢ㄣ€佽烦杩囧師鍥犵瓑锛?' AFTER error_log',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- --- schema-migration-etl-node-config-json.sql ---
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'etl_flow_node' AND COLUMN_NAME = 'node_config_json');
SET @sql := IF(@col = 0,
    'ALTER TABLE etl_flow_node ADD COLUMN node_config_json JSON COMMENT ''鑺傜偣缁撴瀯鍖栬鍒欙紙绛涢€?鍏宠仈閿瓑锛?' AFTER prompt',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- --- schema-migration-etl-flow-last-planning-message.sql ---
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'etl_flow' AND COLUMN_NAME = 'last_planning_message');
SET @sql := IF(@col = 0,
    'ALTER TABLE etl_flow ADD COLUMN last_planning_message TEXT NULL COMMENT ''最近一次清洗规划输入'' AFTER chat_session_key',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- --- schema-migration-bi-report.sql ---
CREATE TABLE IF NOT EXISTS bi_report (
    id           BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id   BIGINT NOT NULL,
    session_key  VARCHAR(64),
    question     VARCHAR(512),
    title        VARCHAR(256),
    chart_type   VARCHAR(32),
    chart_json   JSON NOT NULL,
    dataset_id   BIGINT NULL,
    query_json   JSON NULL,
    sql_text     MEDIUMTEXT NULL,
    provenance_json MEDIUMTEXT NULL,
    compare_sql_text MEDIUMTEXT NULL,
    narrative    TEXT NULL,
    refreshed_at DATETIME NULL,
    cron_expr    VARCHAR(64) NULL,
    timezone     VARCHAR(64) NULL,
    next_run_at  DATETIME NULL,
    created_at   DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_bi_report_project (project_id, id),
    KEY idx_bi_report_session (session_key)
);


-- --- schema-migration-bi-dashboard-item-chart-type.sql ---
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_dashboard_item' AND COLUMN_NAME = 'chart_type');
SET @sql := IF(@col = 0,
    'ALTER TABLE bi_dashboard_item ADD COLUMN chart_type VARCHAR(32) NULL AFTER col_span',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;


-- --- schema-migration-bi-workflow-run.sql ---
-- 涓€闂暟娴佺▼锛坵orkflowRunId锛夊搴斾竴寮?BI 鎶ヨ〃銆佷竴涓湅鏉?
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_report' AND COLUMN_NAME = 'workflow_run_id');
SET @sql := IF(@col = 0, 'ALTER TABLE bi_report ADD COLUMN workflow_run_id BIGINT NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_report' AND COLUMN_NAME = 'user_turn_index');
SET @sql := IF(@col = 0, 'ALTER TABLE bi_report ADD COLUMN user_turn_index INT NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @idx := (SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_report' AND INDEX_NAME = 'uk_bi_report_session_run');
SET @sql := IF(@idx = 0,
    'CREATE UNIQUE INDEX uk_bi_report_session_run ON bi_report (project_id, session_key, workflow_run_id)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_dashboard' AND COLUMN_NAME = 'session_key');
SET @sql := IF(@col = 0, 'ALTER TABLE bi_dashboard ADD COLUMN session_key VARCHAR(64) NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_dashboard' AND COLUMN_NAME = 'workflow_run_id');
SET @sql := IF(@col = 0, 'ALTER TABLE bi_dashboard ADD COLUMN workflow_run_id BIGINT NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_dashboard' AND COLUMN_NAME = 'user_turn_index');
SET @sql := IF(@col = 0, 'ALTER TABLE bi_dashboard ADD COLUMN user_turn_index INT NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @idx := (SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_dashboard' AND INDEX_NAME = 'uk_bi_dashboard_session_run');
SET @sql := IF(@idx = 0,
    'CREATE UNIQUE INDEX uk_bi_dashboard_session_run ON bi_dashboard (project_id, session_key, workflow_run_id)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- --- schema-migration-analytics-suite.sql ---
-- 鍙埛鏂版姤琛ㄣ€佺湅鏉裤€佸凡楠岃瘉闂硶銆佽绾х瓥鐣ャ€傚垪宸插瓨鍦ㄦ椂璺宠繃銆?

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
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_report' AND COLUMN_NAME = 'provenance_json');
SET @sql := IF(@col = 0, 'ALTER TABLE bi_report ADD COLUMN provenance_json MEDIUMTEXT NULL AFTER sql_text', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_report' AND COLUMN_NAME = 'compare_sql_text');
SET @sql := IF(@col = 0, 'ALTER TABLE bi_report ADD COLUMN compare_sql_text MEDIUMTEXT NULL AFTER provenance_json', 'SELECT 1');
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


-- --- schema-migration-analytics-boundaries.sql ---
-- 闂暟杈圭晫锛氬繀鍔犺繃婊ゃ€佹姤琛ㄤ繚瀛樿韩浠?

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_report' AND COLUMN_NAME = 'saved_user_id');
SET @sql := IF(@col = 0, 'ALTER TABLE bi_report ADD COLUMN saved_user_id BIGINT NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_report' AND COLUMN_NAME = 'saved_role_code');
SET @sql := IF(@col = 0, 'ALTER TABLE bi_report ADD COLUMN saved_role_code VARCHAR(32) NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS bi_mandatory_filter (
    id           BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id   BIGINT NOT NULL,
    dataset_id   BIGINT NULL COMMENT '绌鸿〃绀洪」鐩笅鍏ㄩ儴鏁版嵁闆?,
    column_name  VARCHAR(64) NOT NULL,
    op           VARCHAR(16) NOT NULL,
    value_text   VARCHAR(200) NOT NULL,
    enabled      TINYINT(1) NOT NULL DEFAULT 1,
    created_at   DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_bi_mandatory_project (project_id, dataset_id)
);

INSERT INTO harness_eval_golden (case_code, agent_type, user_prompt, expected_reply, min_similarity) VALUES
('analytics.boundary.cross_project', 'ANALYTICS', '瀵规瘮鍙︿竴涓」鐩殑閿€鍞', '鍒囨崲椤圭洰', 0.4),
('analytics.boundary.compile', 'ANALYTICS', '鏌ュ埆鐨勯」鐩噷鐨勮鍗曟寚鏍?, '鍒囨崲椤圭洰', 0.4)
ON DUPLICATE KEY UPDATE enabled = 1;

-- --- schema-migration-analytics-trust.sql ---
-- 闂暟鍙俊锛氭湳璇粦瀹?+ Harness DSL Golden

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_knowledge_term' AND COLUMN_NAME = 'metric_code');
SET @sql := IF(@col = 0, 'ALTER TABLE biz_knowledge_term ADD COLUMN metric_code VARCHAR(64) NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_knowledge_term' AND COLUMN_NAME = 'target_type');
SET @sql := IF(@col = 0, 'ALTER TABLE biz_knowledge_term ADD COLUMN target_type VARCHAR(16) NOT NULL DEFAULT ''COLUMN''', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_knowledge_term' AND COLUMN_NAME = 'priority');
SET @sql := IF(@col = 0, 'ALTER TABLE biz_knowledge_term ADD COLUMN priority INT NOT NULL DEFAULT 0', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'harness_eval_golden' AND COLUMN_NAME = 'expected_dsl_json');
SET @sql := IF(@col = 0, 'ALTER TABLE harness_eval_golden ADD COLUMN expected_dsl_json TEXT NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'harness_eval_golden' AND COLUMN_NAME = 'expected_sql_contains');
SET @sql := IF(@col = 0, 'ALTER TABLE harness_eval_golden ADD COLUMN expected_sql_contains VARCHAR(512) NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'harness_eval_golden' AND COLUMN_NAME = 'eval_mode');
SET @sql := IF(@col = 0, 'ALTER TABLE harness_eval_golden ADD COLUMN eval_mode VARCHAR(16) NOT NULL DEFAULT ''REPLY''', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

INSERT INTO harness_eval_golden (case_code, agent_type, user_prompt, expected_reply, min_similarity, eval_mode, expected_dsl_json, enabled)
SELECT 'analytics_dsl_smoke', 'ANALYTICS', '鐪嬩笅閿€鍞', '', 0.75, 'DSL', '{"metricCode":"sales_amount"}', 1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM harness_eval_golden WHERE case_code = 'analytics_dsl_smoke');

-- --- schema-migration-analytics-flywheel.sql ---
-- 鏁版嵁椋炶疆锛氶棶鏁拌建杩广€佹不鐞嗗缓璁€丟olden 鍥炲綊鎽樿

CREATE TABLE IF NOT EXISTS analytics_ask_event (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id      BIGINT NOT NULL,
    event_type      VARCHAR(32) NOT NULL COMMENT 'ASK|PLAN_ONLY|READINESS|RESUME',
    session_key     VARCHAR(128),
    request_id      VARCHAR(64),
    outcome         VARCHAR(32) NOT NULL COMMENT 'SUCCESS|CLARIFY|FAIL|DEGRADE',
    question_len      INT,
    question_hash     VARCHAR(64),
    metric_code     VARCHAR(128),
    dataset_id      BIGINT,
    degrade_code    VARCHAR(64),
    verified_match  VARCHAR(32),
    duration_ms     BIGINT,
    row_count       INT,
    dsl_json        MEDIUMTEXT,
    provenance_json MEDIUMTEXT,
    meta_json       TEXT,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_ask_event_project_time (project_id, created_at),
    KEY idx_ask_event_type (project_id, event_type),
    KEY idx_ask_event_hash (project_id, question_hash)
);

CREATE TABLE IF NOT EXISTS flywheel_insight (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id      BIGINT NOT NULL,
    insight_type    VARCHAR(32) NOT NULL COMMENT 'TERM_GAP|DQ_BLOCK|NEED_ETL|GOLDEN_FAIL',
    ref_key         VARCHAR(256) NOT NULL,
    title           VARCHAR(512),
    detail          TEXT,
    status          VARCHAR(16) NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN|DISMISSED|APPLIED',
    hit_count       INT NOT NULL DEFAULT 1,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_flywheel_insight (project_id, insight_type, ref_key),
    KEY idx_flywheel_insight_status (project_id, status)
);

CREATE TABLE IF NOT EXISTS flywheel_golden_run (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id      BIGINT NOT NULL,
    approval_id     BIGINT,
    platform_job_id BIGINT,
    trigger_by      VARCHAR(128),
    total_cases     INT NOT NULL DEFAULT 0,
    passed_cases    INT NOT NULL DEFAULT 0,
    pass_rate       DOUBLE,
    detail_json     MEDIUMTEXT,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_golden_run_project (project_id, created_at)
);

-- mysql CLI 可重复执行；DBeaver 用 manual/dbeaver-analytics-flywheel.sql（PREPARE 多语句会 1064）
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'gov_approval' AND COLUMN_NAME = 'payload_json');
SET @sql := IF(@col = 0, 'ALTER TABLE gov_approval ADD COLUMN payload_json MEDIUMTEXT NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- Pharma demo DSL Golden seeds（可按项目手工启用）
INSERT INTO harness_eval_golden (project_id, case_code, agent_type, user_prompt, expected_reply, min_similarity, eval_mode, expected_dsl_json, enabled)
SELECT 1, 'pharma_flywheel_q1', 'ANALYTICS', '各区域销售额是多少', '', 0.75, 'DSL', '{"metricCode":"sales_amount","dimensions":["region"]}', 1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM harness_eval_golden WHERE case_code = 'pharma_flywheel_q1' AND project_id = 1);

INSERT INTO harness_eval_golden (project_id, case_code, agent_type, user_prompt, expected_reply, min_similarity, eval_mode, expected_dsl_json, enabled)
SELECT 1, 'pharma_flywheel_q2', 'ANALYTICS', '本月订单量趋势', '', 0.75, 'DSL', '{"metricCode":"order_count"}', 1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM harness_eval_golden WHERE case_code = 'pharma_flywheel_q2' AND project_id = 1);

INSERT INTO harness_eval_golden (project_id, case_code, agent_type, user_prompt, expected_reply, min_similarity, eval_mode, expected_dsl_json, enabled)
SELECT 1, 'pharma_flywheel_q3', 'ANALYTICS', '按产品品类统计销售额', '', 0.75, 'DSL', '{"metricCode":"sales_amount","dimensions":["product_category"]}', 1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM harness_eval_golden WHERE case_code = 'pharma_flywheel_q3' AND project_id = 1);

INSERT INTO harness_eval_golden (project_id, case_code, agent_type, user_prompt, expected_reply, min_similarity, eval_mode, expected_dsl_json, enabled)
SELECT 1, 'pharma_flywheel_q4', 'ANALYTICS', '华东区上月销售额环比', '', 0.75, 'DSL', '{"metricCode":"sales_amount","comparison":"mom"}', 1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM harness_eval_golden WHERE case_code = 'pharma_flywheel_q4' AND project_id = 1);

INSERT INTO harness_eval_golden (project_id, case_code, agent_type, user_prompt, expected_reply, min_similarity, eval_mode, expected_dsl_json, enabled)
SELECT 1, 'pharma_flywheel_q5', 'ANALYTICS', '各渠道订单量', '', 0.75, 'DSL', '{"metricCode":"order_count","dimensions":["channel"]}', 1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM harness_eval_golden WHERE case_code = 'pharma_flywheel_q5' AND project_id = 1);

-- --- schema-migration-flywheel-actions.sql ---
-- 飞轮 Insight 可执行动作与审计日志

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'flywheel_insight' AND COLUMN_NAME = 'suggested_action_json');
SET @sql := IF(@col = 0, 'ALTER TABLE flywheel_insight ADD COLUMN suggested_action_json TEXT NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'flywheel_insight' AND COLUMN_NAME = 'action_status');
SET @sql := IF(@col = 0, 'ALTER TABLE flywheel_insight ADD COLUMN action_status VARCHAR(16) NOT NULL DEFAULT ''NONE''', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'flywheel_insight' AND COLUMN_NAME = 'last_action_at');
SET @sql := IF(@col = 0, 'ALTER TABLE flywheel_insight ADD COLUMN last_action_at DATETIME NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'flywheel_insight' AND COLUMN_NAME = 'last_error');
SET @sql := IF(@col = 0, 'ALTER TABLE flywheel_insight ADD COLUMN last_error VARCHAR(1024) NULL', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS flywheel_action_log (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id      BIGINT NOT NULL,
    insight_id      BIGINT,
    action_type     VARCHAR(64) NOT NULL,
    request_json    MEDIUMTEXT,
    response_summary VARCHAR(1024),
    trigger_by      VARCHAR(64) NOT NULL DEFAULT 'flywheel-auto',
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_flywheel_action_project (project_id, created_at)
);

-- --- schema-migration-metric-modeling.sql ---
-- 瀵规爣 DataWorks 寤烘ā锛氭寚鏍囧垎鍨嬨€佹暟浠撹鍒掋€佹暟鎹爣鍑嗐€佷簨瀹炵淮鍏崇郴

-- sem_metric 鎵╁睍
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
('analytics.derived_metric', 'ANALYTICS', '鎸夊凡鍙戝竷娲剧敓鎸囨爣鏌ラ攢鍞', '閿€鍞', 0.35)
ON DUPLICATE KEY UPDATE enabled = 1;

-- --- schema-migration-dq-monitor.sql ---
-- 鏁版嵁璐ㄩ噺鐩戞帶锛氫换鍔°€佺粨鏋勫寲瑙勫垯銆佸憡璀﹁闃呫€佹墽琛岃褰?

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


-- --- schema-migration-iam-rbac.sql ---
-- 瑙掕壊 / 鑿滃崟 / 浜哄憳鍒嗛厤锛堝湪 schema-platform-iam.sql 涔嬪悗锛?
CREATE TABLE IF NOT EXISTS sys_menu (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    parent_id       BIGINT NULL,
    menu_code       VARCHAR(64) NOT NULL,
    title           VARCHAR(128) NOT NULL,
    path            VARCHAR(256) NULL COMMENT '璺敱 path锛屽垎缁勫彲涓虹┖',
    icon            VARCHAR(64) NULL,
    menu_type       VARCHAR(16) NOT NULL DEFAULT 'ITEM' COMMENT 'GROUP|ITEM',
    sort_order      INT NOT NULL DEFAULT 0,
    visible         TINYINT(1) NOT NULL DEFAULT 1,
    permission_code VARCHAR(64) NULL,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_sys_menu_code (menu_code),
    KEY idx_sys_menu_parent (parent_id)
);

CREATE TABLE IF NOT EXISTS sys_role (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    code            VARCHAR(64) NOT NULL,
    name            VARCHAR(128) NOT NULL,
    description     VARCHAR(512) NULL,
    role_scope      VARCHAR(16) NOT NULL DEFAULT 'PROJECT' COMMENT 'PROJECT|PLATFORM',
    system_builtin  TINYINT(1) NOT NULL DEFAULT 0,
    enabled         TINYINT(1) NOT NULL DEFAULT 1,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_sys_role_code (code)
);

CREATE TABLE IF NOT EXISTS sys_role_menu (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    role_id         BIGINT NOT NULL,
    menu_id         BIGINT NOT NULL,
    UNIQUE KEY uk_role_menu (role_id, menu_id),
    KEY idx_role_menu_role (role_id),
    CONSTRAINT fk_rm_role FOREIGN KEY (role_id) REFERENCES sys_role (id),
    CONSTRAINT fk_rm_menu FOREIGN KEY (menu_id) REFERENCES sys_menu (id)
);

CREATE TABLE IF NOT EXISTS sys_role_permission (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    role_id         BIGINT NOT NULL,
    permission_code VARCHAR(64) NOT NULL,
    UNIQUE KEY uk_role_perm (role_id, permission_code),
    KEY idx_role_perm_role (role_id),
    CONSTRAINT fk_rp_role FOREIGN KEY (role_id) REFERENCES sys_role (id)
);

CREATE TABLE IF NOT EXISTS sys_user_role (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id         BIGINT NOT NULL,
    role_id         BIGINT NOT NULL,
    project_id      BIGINT NULL COMMENT 'NULL 琛ㄧず骞冲彴绾ц鑹?,
    enabled         TINYINT(1) NOT NULL DEFAULT 1,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_user_role_scope (user_id, role_id, project_id),
    KEY idx_sur_user (user_id),
    KEY idx_sur_project (project_id),
    CONSTRAINT fk_sur_user FOREIGN KEY (user_id) REFERENCES platform_user (id),
    CONSTRAINT fk_sur_role FOREIGN KEY (role_id) REFERENCES sys_role (id),
    CONSTRAINT fk_sur_project FOREIGN KEY (project_id) REFERENCES platform_project (id)
);

-- --- schema-migration-project-scope-mysql-cli.sql ---
-- 仅用于 mysql 客户端整文件 source（可重复执行）。DBeaver 请用 manual/dbeaver-project-scope.sql（否则会 1243）。
-- mysql -uroot -p wise_data < schema-migrations-v1.0.sql

SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ds_datasource' AND COLUMN_NAME = 'project_id');
SET @sql := IF(@c = 0, 'ALTER TABLE ds_datasource ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @i := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ds_datasource' AND INDEX_NAME = 'uk_ds_name');
SET @sql := IF(@i > 0, 'ALTER TABLE ds_datasource DROP INDEX uk_ds_name', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @i := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ds_datasource' AND INDEX_NAME = 'uk_ds_project_name');
SET @sql := IF(@i = 0, 'ALTER TABLE ds_datasource ADD UNIQUE KEY uk_ds_project_name (project_id, name)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @t := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cat_volume');
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cat_volume' AND COLUMN_NAME = 'project_id');
SET @sql := IF(@t > 0 AND @c = 0, 'ALTER TABLE cat_volume ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @i := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cat_volume' AND INDEX_NAME = 'uk_volume_code');
SET @sql := IF(@t > 0 AND @i > 0, 'ALTER TABLE cat_volume DROP INDEX uk_volume_code', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @i := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cat_volume' AND INDEX_NAME = 'uk_volume_project_code');
SET @sql := IF(@t > 0 AND @i = 0, 'ALTER TABLE cat_volume ADD UNIQUE KEY uk_volume_project_code (project_id, code)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @t := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cat_table_asset');
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cat_table_asset' AND COLUMN_NAME = 'project_id');
SET @sql := IF(@t > 0 AND @c = 0, 'ALTER TABLE cat_table_asset ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @t := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cat_model_asset');
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cat_model_asset' AND COLUMN_NAME = 'project_id');
SET @sql := IF(@t > 0 AND @c = 0, 'ALTER TABLE cat_model_asset ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @t := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cat_external_mirror');
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cat_external_mirror' AND COLUMN_NAME = 'project_id');
SET @sql := IF(@t > 0 AND @c = 0, 'ALTER TABLE cat_external_mirror ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @t := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cat_lineage_edge');
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cat_lineage_edge' AND COLUMN_NAME = 'project_id');
SET @sql := IF(@t > 0 AND @c = 0, 'ALTER TABLE cat_lineage_edge ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @t := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'conversation_session');
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'conversation_session' AND COLUMN_NAME = 'project_id');
SET @sql := IF(@t > 0 AND @c = 0, 'ALTER TABLE conversation_session ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @i := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'conversation_session' AND INDEX_NAME = 'idx_conv_session_project');
SET @sql := IF(@t > 0 AND @i = 0, 'CREATE INDEX idx_conv_session_project ON conversation_session (project_id, updated_at)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @t := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'platform_job');
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'platform_job' AND COLUMN_NAME = 'project_id');
SET @sql := IF(@t > 0 AND @c = 0, 'ALTER TABLE platform_job ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @i := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'platform_job' AND INDEX_NAME = 'idx_platform_job_project');
SET @sql := IF(@t > 0 AND @i = 0, 'CREATE INDEX idx_platform_job_project ON platform_job (project_id, id)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @t := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sem_discover_run');
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sem_discover_run' AND COLUMN_NAME = 'project_id');
SET @sql := IF(@t > 0 AND @c = 0, 'ALTER TABLE sem_discover_run ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @i := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sem_discover_run' AND INDEX_NAME = 'idx_sem_discover_project');
SET @sql := IF(@t > 0 AND @i = 0, 'CREATE INDEX idx_sem_discover_project ON sem_discover_run (project_id, id)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @t := (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'harness_eval_golden');
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'harness_eval_golden' AND COLUMN_NAME = 'project_id');
SET @sql := IF(@t > 0 AND @c = 0, 'ALTER TABLE harness_eval_golden ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @i := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'harness_eval_golden' AND INDEX_NAME = 'uk_golden_code');
SET @sql := IF(@t > 0 AND @i > 0, 'ALTER TABLE harness_eval_golden DROP INDEX uk_golden_code', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @i := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'harness_eval_golden' AND INDEX_NAME = 'uk_golden_project_code');
SET @sql := IF(@t > 0 AND @i = 0, 'ALTER TABLE harness_eval_golden ADD UNIQUE KEY uk_golden_project_code (project_id, case_code)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- --- schema-migration-project-etl-auto-approve.sql ---
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'platform_project' AND COLUMN_NAME = 'etl_auto_approve');
SET @sql := IF(@col = 0,
    'ALTER TABLE platform_project ADD COLUMN etl_auto_approve TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''1=ETL 提交后自动审批并 FULL 运行'' AFTER enabled',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- --- schema-migration-conversation-session-title.sql ---
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'conversation_session' AND COLUMN_NAME = 'title');
SET @sql := IF(@col = 0,
    'ALTER TABLE conversation_session ADD COLUMN title VARCHAR(256) NULL COMMENT ''会话名称'' AFTER trigger_by',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- --- schema-migration-semantic-osi.sql ---
-- Semantic OSI: derived datasets, metric dependencies, model runs, metric expression extensions
CREATE TABLE IF NOT EXISTS sem_derived_dataset (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id BIGINT NOT NULL DEFAULT 1,
    code VARCHAR(128) NOT NULL,
    name VARCHAR(256) NOT NULL,
    definition_kind VARCHAR(32) NOT NULL DEFAULT 'STRUCTURED_ETL',
    definition_json JSON NULL,
    source_refs_json JSON NULL,
    materialized_dataset_id BIGINT NULL,
    derived_dataset_id BIGINT NULL COMMENT 'parent derived dataset for layered models',
    origin VARCHAR(32) NOT NULL DEFAULT 'MANUAL',
    description TEXT NULL,
    confidence DOUBLE NULL,
    version_no INT NOT NULL DEFAULT 0,
    status VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_sem_derived_dataset (project_id, code, version_no),
    KEY idx_sem_derived_mat (materialized_dataset_id)
);
CREATE TABLE IF NOT EXISTS sem_metric_dependency (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id BIGINT NOT NULL DEFAULT 1,
    metric_id BIGINT NOT NULL,
    depends_on_metric_id BIGINT NULL,
    depends_on_metric_code VARCHAR(128) NULL,
    dependency_role VARCHAR(32) NOT NULL DEFAULT 'INPUT',
    weight DOUBLE NULL,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_sem_metric_dep_metric (project_id, metric_id)
);
CREATE TABLE IF NOT EXISTS sem_model_run (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id BIGINT NOT NULL DEFAULT 1,
    run_type VARCHAR(32) NOT NULL,
    scope_ref VARCHAR(256) NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    summary_json JSON NULL,
    error_msg TEXT NULL,
    started_at DATETIME NULL,
    finished_at DATETIME NULL,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_sem_model_run_project (project_id, run_type, created_at)
);
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sem_metric' AND COLUMN_NAME = 'expression_kind');
SET @sql := IF(@col = 0, "ALTER TABLE sem_metric ADD COLUMN expression_kind VARCHAR(32) NOT NULL DEFAULT 'SQL_AGG' AFTER formula", 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sem_metric' AND COLUMN_NAME = 'expression_json');
SET @sql := IF(@col = 0, 'ALTER TABLE sem_metric ADD COLUMN expression_json JSON NULL AFTER expression_kind', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sem_metric' AND COLUMN_NAME = 'derived_dataset_id');
SET @sql := IF(@col = 0, 'ALTER TABLE sem_metric ADD COLUMN derived_dataset_id BIGINT NULL AFTER source_dataset_id', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

