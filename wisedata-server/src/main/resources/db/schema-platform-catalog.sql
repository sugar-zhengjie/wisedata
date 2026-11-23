-- Platform job index + conversation + catalog + ingest (run after schema.sql)

CREATE TABLE IF NOT EXISTS platform_job (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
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
    KEY idx_platform_session (session_id)
);

CREATE TABLE IF NOT EXISTS conversation_session (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    session_key     VARCHAR(64) NOT NULL,
    trigger_by      VARCHAR(128) DEFAULT 'ui',
    slots_json      JSON,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_session_key (session_key)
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
    code            VARCHAR(128) NOT NULL,
    name            VARCHAR(256) NOT NULL,
    volume_type     VARCHAR(32) NOT NULL DEFAULT 'FILE_SET',
    storage_uri     VARCHAR(1024) NOT NULL,
    remark          VARCHAR(512),
    enabled         TINYINT(1) DEFAULT 1,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_volume_code (code)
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
    name            VARCHAR(256) NOT NULL,
    version         VARCHAR(64),
    endpoint        VARCHAR(512),
    remark          VARCHAR(512),
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS cat_external_mirror (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    name            VARCHAR(256) NOT NULL,
    datasource_id   BIGINT,
    mirror_config   JSON,
    enabled         TINYINT(1) DEFAULT 1,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS cat_lineage_edge (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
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