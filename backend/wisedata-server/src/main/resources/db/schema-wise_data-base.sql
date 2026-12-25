-- =============================================================================
-- WiseData MySQL wise_data 基线 DDL（v1.0，勿单独执行；由 mysql-wise_data-bootstrap.sql SOURCE）
-- =============================================================================
USE wise_data;

-- --- schema.sql ---
-- 慧数 WiseData - MySQL Business Schema

CREATE TABLE IF NOT EXISTS ds_datasource (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id      BIGINT NOT NULL DEFAULT 1,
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

-- --- schema-semantic.sql ---
-- Unity Semantics + governance approval

CREATE TABLE IF NOT EXISTS sem_version (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    version_no      INT NOT NULL,
    status          VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    published_at    DATETIME,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_sem_version (version_no)
);

CREATE TABLE IF NOT EXISTS sem_entity (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    code            VARCHAR(128) NOT NULL,
    name            VARCHAR(256) NOT NULL,
    description     TEXT,
    version_no      INT NOT NULL DEFAULT 0,
    status          VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_sem_entity (code, version_no)
);

CREATE TABLE IF NOT EXISTS sem_property (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    entity_id       BIGINT NOT NULL,
    code            VARCHAR(128) NOT NULL,
    name            VARCHAR(256) NOT NULL,
    data_type       VARCHAR(64),
    version_no      INT NOT NULL DEFAULT 0,
    status          VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    KEY idx_sem_prop_entity (entity_id)
);

CREATE TABLE IF NOT EXISTS sem_metric (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    code            VARCHAR(128) NOT NULL,
    name            VARCHAR(256) NOT NULL,
    formula         TEXT,
    version_no      INT NOT NULL DEFAULT 0,
    status          VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_sem_metric (code, version_no)
);

CREATE TABLE IF NOT EXISTS sem_dimension (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    code            VARCHAR(128) NOT NULL,
    name            VARCHAR(256) NOT NULL,
    version_no      INT NOT NULL DEFAULT 0,
    status          VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_sem_dimension (code, version_no)
);

CREATE TABLE IF NOT EXISTS sem_binding (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    logical_type    VARCHAR(32) NOT NULL,
    logical_id      BIGINT NOT NULL,
    dataset_id      BIGINT,
    column_name     VARCHAR(128),
    volume_id       BIGINT,
    artifact_id     BIGINT,
    version_no      INT NOT NULL DEFAULT 0,
    KEY idx_sem_bind_logical (logical_type, logical_id)
);

CREATE TABLE IF NOT EXISTS gov_approval (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    target_type     VARCHAR(32) NOT NULL,
    target_id       BIGINT NOT NULL,
    status          VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    submitted_by    VARCHAR(128),
    decided_by      VARCHAR(128),
    comment         TEXT,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    decided_at      DATETIME,
    KEY idx_gov_status (status)
);

-- --- schema-platform-catalog.sql ---
-- Platform job index + conversation + catalog + ingest (run after schema.sql)

CREATE TABLE IF NOT EXISTS platform_job (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id      BIGINT NOT NULL DEFAULT 1,
    job_type        VARCHAR(32) NOT NULL,
    status          VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    ref_type        VARCHAR(64),
    ref_id          BIGINT,
    session_id      VARCHAR(64),
    parent_job_id   BIGINT,
    error_msg       TEXT,
    trigger_by      VARCHAR(128) DEFAULT 'system',
    started_at      DATETIME,
    finished_at     DATETIME,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_platform_job_type (job_type, status),
    KEY idx_platform_session (session_id),
    KEY idx_platform_job_project (project_id, id)
);

CREATE TABLE IF NOT EXISTS conversation_session (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id      BIGINT NOT NULL DEFAULT 1,
    session_key     VARCHAR(64) NOT NULL,
    trigger_by      VARCHAR(128) DEFAULT 'ui',
    slots_json      JSON,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_session_key (session_key),
    KEY idx_conv_session_project (project_id, updated_at)
);

CREATE TABLE IF NOT EXISTS conversation_message (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    session_id      BIGINT NOT NULL,
    role            VARCHAR(16) NOT NULL,
    content         TEXT,
    agent_type      VARCHAR(32),
    events_json     JSON,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_conv_msg_session (session_id)
);

CREATE TABLE IF NOT EXISTS harness_trace_span (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    session_id      VARCHAR(64),
    agent_type      VARCHAR(32),
    tool_name       VARCHAR(128),
    duration_ms     BIGINT,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_trace_session (session_id)
);

CREATE TABLE IF NOT EXISTS cat_table_asset (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id      BIGINT NOT NULL DEFAULT 1,
    name            VARCHAR(256) NOT NULL,
    asset_type      VARCHAR(32) NOT NULL DEFAULT 'TABLE',
    dataset_id      BIGINT,
    schema_json     JSON,
    remark          VARCHAR(512),
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS cat_volume (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id      BIGINT NOT NULL DEFAULT 1,
    code            VARCHAR(128) NOT NULL,
    name            VARCHAR(256) NOT NULL,
    volume_type     VARCHAR(32) NOT NULL DEFAULT 'FILE_SET',
    storage_uri     VARCHAR(1024) NOT NULL,
    remark          VARCHAR(512),
    enabled         TINYINT(1) DEFAULT 1,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_volume_project_code (project_id, code)
);

CREATE TABLE IF NOT EXISTS cat_volume_object (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    volume_id       BIGINT NOT NULL,
    relative_path   VARCHAR(1024) NOT NULL,
    size_bytes      BIGINT DEFAULT 0,
    content_type    VARCHAR(128),
    checksum        VARCHAR(128),
    mtime           DATETIME,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_vol_obj (volume_id)
);

CREATE TABLE IF NOT EXISTS cat_model_asset (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id      BIGINT NOT NULL DEFAULT 1,
    name            VARCHAR(256) NOT NULL,
    version         VARCHAR(64),
    endpoint        VARCHAR(512),
    remark          VARCHAR(512),
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS cat_external_mirror (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id      BIGINT NOT NULL DEFAULT 1,
    name            VARCHAR(256) NOT NULL,
    datasource_id   BIGINT,
    mirror_config   JSON,
    enabled         TINYINT(1) DEFAULT 1,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS cat_lineage_edge (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id      BIGINT NOT NULL DEFAULT 1,
    from_ref        VARCHAR(256) NOT NULL,
    to_ref          VARCHAR(256) NOT NULL,
    edge_type       VARCHAR(64) NOT NULL,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_lineage_from (from_ref),
    KEY idx_lineage_to (to_ref)
);

CREATE TABLE IF NOT EXISTS ingest_job (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    volume_id       BIGINT NOT NULL,
    platform_job_id BIGINT,
    status          VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    session_id      VARCHAR(64),
    trigger_by      VARCHAR(128) DEFAULT 'system',
    error_msg       TEXT,
    started_at      DATETIME,
    finished_at     DATETIME,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_ingest_volume (volume_id),
    KEY idx_ingest_status (status)
);

CREATE TABLE IF NOT EXISTS ingest_object_run (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    ingest_job_id   BIGINT NOT NULL,
    object_id       BIGINT,
    status          VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    error_msg       TEXT,
    started_at      DATETIME,
    finished_at     DATETIME,
    KEY idx_ingest_obj_job (ingest_job_id)
);

CREATE TABLE IF NOT EXISTS volume_artifact (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    volume_id       BIGINT NOT NULL,
    ingest_job_id   BIGINT,
    artifact_type   VARCHAR(32) NOT NULL,
    ref_key         VARCHAR(512),
    payload_json    JSON,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_artifact_volume (volume_id)
);

-- --- schema-harness-capabilities.sql ---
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

-- --- schema-platform-pillars-ext.sql ---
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

-- --- schema-platform-project.sql ---
-- 多项目 + 数仓分层扩展 + 知识分片（RAG BM25）
-- 执行顺序：在 schema.sql、schema-semantic.sql 之后

CREATE TABLE IF NOT EXISTS platform_project (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    code            VARCHAR(64)  NOT NULL,
    name            VARCHAR(256) NOT NULL,
    remark          VARCHAR(512),
    enabled         TINYINT(1) DEFAULT 1,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_project_code (code)
);

INSERT INTO platform_project (id, code, name, remark, enabled)
SELECT 1, 'default', '默认项目', '历史数据回填', 1
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM platform_project WHERE id = 1);

-- ds_dataset
ALTER TABLE ds_dataset
    ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;
ALTER TABLE ds_dataset DROP INDEX uk_dataset_code;
ALTER TABLE ds_dataset ADD UNIQUE KEY uk_dataset_project_code (project_id, code);
ALTER TABLE ds_dataset ADD KEY idx_dataset_project (project_id);

-- etl_flow
ALTER TABLE etl_flow
    ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id,
    ADD COLUMN status VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    ADD COLUMN submitted_by VARCHAR(128),
    ADD COLUMN approved_by VARCHAR(128),
    ADD COLUMN approved_at DATETIME,
    ADD COLUMN logic_graph_hash VARCHAR(64);
ALTER TABLE etl_flow ADD KEY idx_flow_project (project_id);

-- etl_flow_node
ALTER TABLE etl_flow_node
    ADD COLUMN target_layer VARCHAR(32) NULL COMMENT 'ODS/DWD/DWS/DIM/ADS',
    ADD COLUMN output_dataset_code VARCHAR(128) NULL,
    ADD COLUMN output_dataset_id BIGINT NULL;

-- knowledge_chunk（混合 RAG / BM25）
CREATE TABLE IF NOT EXISTS knowledge_chunk (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id      BIGINT NOT NULL DEFAULT 1,
    vector_type     VARCHAR(32) NOT NULL,
    source_type     VARCHAR(32) NOT NULL,
    source_id       BIGINT NOT NULL,
    chunk_no        INT NOT NULL DEFAULT 0,
    content         TEXT NOT NULL,
    summary         VARCHAR(1024) NOT NULL,
    content_hash    VARCHAR(64),
    metadata_json   JSON,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_kc_project (project_id),
    KEY idx_kc_source (source_type, source_id),
    FULLTEXT KEY ft_kc_summary_content (summary, content)
);

-- 语义表 project 作用域（渐进）
ALTER TABLE sem_metric ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;
ALTER TABLE sem_dimension ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;
ALTER TABLE sem_entity ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;

-- --- schema-platform-iam.sql ---
-- 用户与项目成员（IAM）— 在 schema-platform-project.sql 之后执行

CREATE TABLE IF NOT EXISTS platform_user (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    username        VARCHAR(64)  NOT NULL,
    password_hash   VARCHAR(128) NOT NULL,
    display_name    VARCHAR(128),
    platform_admin  TINYINT(1) NOT NULL DEFAULT 0,
    enabled         TINYINT(1) NOT NULL DEFAULT 1,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_user_username (username)
);

CREATE TABLE IF NOT EXISTS platform_project_member (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id      BIGINT NOT NULL,
    user_id         BIGINT NOT NULL,
    role_code       VARCHAR(32) NOT NULL DEFAULT 'VIEWER',
    enabled         TINYINT(1) NOT NULL DEFAULT 1,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_project_member (project_id, user_id),
    KEY idx_member_user (user_id),
    CONSTRAINT fk_member_project FOREIGN KEY (project_id) REFERENCES platform_project (id),
    CONSTRAINT fk_member_user FOREIGN KEY (user_id) REFERENCES platform_user (id)
);

-- --- schema-platform-m6-ext.sql ---
-- M6 扩展：项目作用域 + 语义图谱边

ALTER TABLE biz_knowledge_term
    ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;
ALTER TABLE biz_knowledge_term ADD KEY idx_term_project (project_id);

ALTER TABLE gov_approval
    ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;
ALTER TABLE gov_approval ADD KEY idx_approval_project (project_id);

ALTER TABLE cat_lineage_edge
    ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;
ALTER TABLE cat_lineage_edge ADD KEY idx_lineage_project (project_id);

CREATE TABLE IF NOT EXISTS sem_graph_edge (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id      BIGINT NOT NULL DEFAULT 1,
    from_type       VARCHAR(32) NOT NULL,
    from_id         BIGINT NOT NULL,
    to_type         VARCHAR(32) NOT NULL,
    to_id           BIGINT NOT NULL,
    relation        VARCHAR(64) NOT NULL,
    source          VARCHAR(16) NOT NULL DEFAULT 'AUTO',
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_sge_project (project_id),
    KEY idx_sge_from (from_type, from_id),
    KEY idx_sge_to (to_type, to_id)
);

-- --- schema-semantics-v3.sql ---
-- Unity 语义：自动发现字段 + 发现批次审计（人工维护后再发布）
-- 若列已存在可跳过对应 ALTER 语句

ALTER TABLE sem_metric
    ADD COLUMN description TEXT NULL,
    ADD COLUMN origin VARCHAR(16) NOT NULL DEFAULT 'MANUAL',
    ADD COLUMN confidence DOUBLE NULL,
    ADD COLUMN source_dataset_id BIGINT NULL;

ALTER TABLE sem_dimension
    ADD COLUMN description TEXT NULL,
    ADD COLUMN origin VARCHAR(16) NOT NULL DEFAULT 'MANUAL',
    ADD COLUMN confidence DOUBLE NULL,
    ADD COLUMN source_dataset_id BIGINT NULL;

ALTER TABLE sem_entity
    ADD COLUMN origin VARCHAR(16) NOT NULL DEFAULT 'MANUAL',
    ADD COLUMN confidence DOUBLE NULL,
    ADD COLUMN source_dataset_id BIGINT NULL;

ALTER TABLE sem_binding
    ADD COLUMN status VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    ADD COLUMN origin VARCHAR(16) NOT NULL DEFAULT 'MANUAL',
    ADD COLUMN confidence DOUBLE NULL;

CREATE TABLE IF NOT EXISTS sem_discover_run (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    project_id      BIGINT NOT NULL DEFAULT 1,
    source_type     VARCHAR(32) NOT NULL COMMENT 'DATASET|VOLUME',
    source_id       BIGINT NOT NULL,
    triggered_by    VARCHAR(128),
    metrics_created INT DEFAULT 0,
    dimensions_created INT DEFAULT 0,
    bindings_created INT DEFAULT 0,
    summary_json    TEXT,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    KEY idx_discover_src (source_type, source_id)
);

-- --- schema-harness-eval-v2.sql ---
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
    project_id      BIGINT NOT NULL DEFAULT 1,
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

-- --- schema-platform-ai-ready.sql ---
-- AI Ready 扫尾：知识文档项目隔离 + Golden 用例
-- 依赖：先执行 schema-harness-eval-v2.sql（harness_eval_golden 表）

ALTER TABLE agent_knowledge_doc
    ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;
ALTER TABLE agent_knowledge_doc ADD KEY idx_agent_doc_project (project_id);

INSERT INTO harness_eval_golden (case_code, agent_type, user_prompt, expected_reply, min_similarity) VALUES
('warehouse.reuse_hint', 'ANALYTICS', '按已发布指标汇总销售', '复用', 0.45),
('warehouse.rag', 'ANALYTICS', '建仓 分层 dwd', 'ETL', 0.4),
('governance.etl_flow', 'GOVERNANCE', 'etl 流程审批', '审批', 0.45)
ON DUPLICATE KEY UPDATE enabled = 1;

-- --- schema-platform-model-project.sql ---
-- 项目级 AI 模型配置
-- 在 schema.sql（含 ai_model_config）之后执行

ALTER TABLE ai_model_config
    ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;

UPDATE ai_model_config SET project_id = 1 WHERE project_id IS NULL OR project_id = 0;

ALTER TABLE ai_model_config DROP INDEX uk_model_name;
ALTER TABLE ai_model_config ADD UNIQUE KEY uk_model_project_name (project_id, name);
ALTER TABLE ai_model_config ADD KEY idx_model_project_type (project_id, model_type, enabled);

