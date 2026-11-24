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