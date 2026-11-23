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