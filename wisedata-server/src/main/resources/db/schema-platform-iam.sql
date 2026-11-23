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