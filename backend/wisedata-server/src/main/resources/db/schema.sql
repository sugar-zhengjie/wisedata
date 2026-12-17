-- 慧数 WiseData - MySQL Business Schema

CREATE TABLE IF NOT EXISTS ds_datasource (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    name            VARCHAR(128) NOT NULL,
    type            VARCHAR(32)  NOT NULL COMMENT 'MYSQL, PGSQL, DORIS',
    jdbc_url        VARCHAR(512) NOT NULL,
    username        VARCHAR(128) NOT NULL,
    password_cipher VARCHAR(512) NOT NULL,
    remark          VARCHAR(512),
    enabled         TINYINT(1) DEFAULT 1,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_ds_name (name)
);

CREATE TABLE IF NOT EXISTS ds_dataset (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    code            VARCHAR(128) NOT NULL,
    name            VARCHAR(256) NOT NULL,
    layer           VARCHAR(32)  NOT NULL DEFAULT 'ODS',
    datasource_id   BIGINT,
    source_ref      VARCHAR(512) COMMENT 'external source table for ODS sync',
    storage_type    VARCHAR(32)  NOT NULL COMMENT 'WAREHOUSE_TABLE, FILE_IMPORT',
    storage_ref     VARCHAR(512) NOT NULL COMMENT 'physical table or file path',
    schema_json     JSON,
    row_count       BIGINT DEFAULT 0,
    remark          VARCHAR(512),
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_dataset_code (code),
    KEY idx_dataset_ds (datasource_id)
);

CREATE TABLE IF NOT EXISTS ds_dataset_column (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    dataset_id      BIGINT NOT NULL,
    column_name     VARCHAR(128) NOT NULL COMMENT 'warehouse physical column name',
    column_alias    VARCHAR(256) COMMENT 'import/display column name',
    column_type     VARCHAR(64)  NOT NULL,
    nullable_flag   TINYINT(1) DEFAULT 1,
    column_comment  VARCHAR(512),
    ordinal_pos     INT DEFAULT 0,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_col_dataset (dataset_id)
);

CREATE TABLE IF NOT EXISTS ds_sync_task (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    dataset_id      BIGINT NOT NULL,
    trigger_type    VARCHAR(16) NOT NULL DEFAULT 'MANUAL',
    cron_expr       VARCHAR(64),
    enabled         TINYINT(1) DEFAULT 1,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_sync_dataset (dataset_id)
);

CREATE TABLE IF NOT EXISTS ds_sync_log (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    dataset_id      BIGINT NOT NULL,
    trigger_type    VARCHAR(16) NOT NULL,
    status          VARCHAR(32) NOT NULL,
    rows_synced     BIGINT DEFAULT 0,
    error_msg       TEXT,
    started_at      DATETIME,
    finished_at     DATETIME,
    KEY idx_sync_log_dataset (dataset_id)
);

CREATE TABLE IF NOT EXISTS ai_model_config (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    name            VARCHAR(128) NOT NULL,
    model_type      VARCHAR(32) NOT NULL COMMENT 'CHAT, EMBEDDING, RERANK',
    provider        VARCHAR(64) NOT NULL,
    base_url        VARCHAR(512),
    api_key_cipher  VARCHAR(1024),
    model_name      VARCHAR(128) NOT NULL,
    extra_params    JSON COMMENT 'temperature/maxTokens/topP/dimensions/vectorTableName',
    is_default      TINYINT(1) DEFAULT 0,
    enabled         TINYINT(1) DEFAULT 1,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_model_name (name)
);

CREATE TABLE IF NOT EXISTS biz_knowledge_term (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    term            VARCHAR(256) NOT NULL,
    definition      TEXT NOT NULL,
    synonyms        VARCHAR(1024),
    dataset_id      BIGINT COMMENT '映射数据集ID',
    column_name     VARCHAR(128) COMMENT '映射字段名',
    table_name      VARCHAR(128) COMMENT '映射物理表名',
    agent_id        VARCHAR(64) DEFAULT 'etl',
    enabled         TINYINT(1) DEFAULT 1,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_term (term)
);

CREATE TABLE IF NOT EXISTS agent_knowledge_doc (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    filename        VARCHAR(512) NOT NULL,
    storage_path    VARCHAR(1024) NOT NULL,
    agent_id        VARCHAR(64) DEFAULT 'etl',
    status          VARCHAR(32) DEFAULT 'PENDING',
    chunk_count     INT DEFAULT 0,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS etl_flow (
    id                  BIGINT PRIMARY KEY AUTO_INCREMENT,
    name                VARCHAR(256) NOT NULL,
    version             INT DEFAULT 1,
    output_dataset_id   BIGINT,
    description         VARCHAR(1024),
    source_session_key  VARCHAR(64) COMMENT '问数规划来源会话 Key',
    chat_session_key    VARCHAR(64) COMMENT 'ETL 流程 AI 对话会话 Key',
    enabled             TINYINT(1) DEFAULT 1,
    created_at          DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at          DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS etl_flow_node (
    id                  BIGINT PRIMARY KEY AUTO_INCREMENT,
    flow_id             BIGINT NOT NULL,
    node_key            VARCHAR(64) NOT NULL,
    node_name           VARCHAR(256) NOT NULL,
    node_type           VARCHAR(64) DEFAULT 'CLEAN',
    position_x          INT DEFAULT 0,
    position_y          INT DEFAULT 0,
    input_dataset_refs  JSON COMMENT 'dataset ids or upstream node keys',
    prompt              TEXT,
    node_config_json    JSON COMMENT '节点结构化规则（筛选/关联键等）',
    template_id         BIGINT,
    created_at          DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at          DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_node_flow (flow_id)
);

CREATE TABLE IF NOT EXISTS etl_flow_edge (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    flow_id         BIGINT NOT NULL,
    from_node_key   VARCHAR(64) NOT NULL,
    to_node_key     VARCHAR(64) NOT NULL,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_edge_flow (flow_id)
);

CREATE TABLE IF NOT EXISTS etl_node_template (
    id                      BIGINT PRIMARY KEY AUTO_INCREMENT,
    name                    VARCHAR(256) NOT NULL,
    transform_type          VARCHAR(64) NOT NULL,
    fixed_prompt_template   TEXT NOT NULL,
    enabled                 TINYINT(1) DEFAULT 1,
    created_at              DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at              DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS etl_job_run (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    flow_id         BIGINT NOT NULL,
    run_mode        VARCHAR(16) NOT NULL DEFAULT 'FULL',
    status          VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    trigger_by      VARCHAR(128) DEFAULT 'system',
    error_msg       TEXT,
    started_at      DATETIME,
    finished_at     DATETIME,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    logic_graph_hash VARCHAR(32) NULL COMMENT '预览时流程逻辑指纹',
    node_logic_hashes_json JSON NULL COMMENT '各 nodeKey 逻辑指纹',
    KEY idx_job_flow (flow_id),
    KEY idx_job_status (status)
);

CREATE TABLE IF NOT EXISTS etl_node_run (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    job_run_id      BIGINT NOT NULL,
    node_id         BIGINT NOT NULL,
    node_key        VARCHAR(64) NOT NULL,
    status          VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    input_schema    JSON,
    output_schema   JSON,
    row_count       BIGINT DEFAULT 0,
    error_log       TEXT,
    run_log         TEXT COMMENT '节点执行摘要（成功、复用、跳过原因等）',
    normalized_query JSON COMMENT 'Clarify/Normalize canonical_query result',
    started_at      DATETIME,
    finished_at     DATETIME,
    KEY idx_node_run_job (job_run_id)
);

CREATE TABLE IF NOT EXISTS etl_node_dataset (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    job_run_id      BIGINT NOT NULL,
    node_id         BIGINT NOT NULL,
    storage_key     VARCHAR(512) NOT NULL,
    warehouse_table VARCHAR(128) COMMENT '节点全量输出数仓表名',
    schema_json     JSON,
    sample_json     JSON,
    row_count       BIGINT DEFAULT 0,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_node_ds_job (job_run_id, node_id)
);

-- Existing deployments:
-- ALTER TABLE ds_dataset ADD COLUMN source_ref VARCHAR(512) COMMENT 'external source table for ODS sync' AFTER datasource_id;
-- ALTER TABLE ai_model_config ADD COLUMN extra_params JSON COMMENT 'temperature/maxTokens/topP/dimensions/vectorTableName' AFTER model_name;
-- ALTER TABLE etl_node_run ADD COLUMN normalized_query JSON COMMENT 'Clarify/Normalize canonical_query result' AFTER error_log;
-- ALTER TABLE etl_node_dataset ADD COLUMN warehouse_table VARCHAR(128) COMMENT '节点全量输出数仓表名' AFTER storage_key;
-- ALTER TABLE biz_knowledge_term ADD COLUMN dataset_id BIGINT COMMENT '映射数据集ID' AFTER synonyms;
-- ALTER TABLE biz_knowledge_term ADD COLUMN column_name VARCHAR(128) COMMENT '映射字段名' AFTER dataset_id;
-- ALTER TABLE biz_knowledge_term ADD COLUMN table_name VARCHAR(128) COMMENT '映射物理表名' AFTER column_name;

INSERT INTO etl_node_template (name, transform_type, fixed_prompt_template) VALUES
('选择列', 'SELECT_COLUMNS', '输入：{inputDatasets}。{userPrompt}。请使用 selectColumns，并 previewSample 确认。'),
('筛选行', 'FILTER_ROWS', '输入：{inputDatasets}。{userPrompt}。请使用 filterRows，并 previewSample 确认。'),
('去重', 'DEDUPLICATE', '输入：{inputDatasets}。{userPrompt}。请使用 distinctRows 去重。'),
('分组聚合', 'GROUP_AGGREGATE', '输入：{inputDatasets}。{userPrompt}。请使用 groupAggregate。'),
('关联数据', 'JOIN', '输入：{inputDatasets}。{userPrompt}。请使用 joinDatasets。'),
('空值填充', 'FILL_NULL', '输入：{inputDatasets}。{userPrompt}。请使用 fillNull。'),
('值替换', 'REPLACE_VALUES', '输入：{inputDatasets}。{userPrompt}。请使用 replaceValues。');
