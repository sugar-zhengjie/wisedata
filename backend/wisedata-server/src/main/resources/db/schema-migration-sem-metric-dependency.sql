-- OSI 指标依赖边（问数自动登记草稿、复合指标解析）。与 schema-migrations-v1.0.sql 中定义一致。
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