-- 项目级 AI 模型配置
-- 在 schema.sql（含 ai_model_config）之后执行

ALTER TABLE ai_model_config
    ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;

UPDATE ai_model_config SET project_id = 1 WHERE project_id IS NULL OR project_id = 0;

ALTER TABLE ai_model_config DROP INDEX uk_model_name;
ALTER TABLE ai_model_config ADD UNIQUE KEY uk_model_project_name (project_id, name);
ALTER TABLE ai_model_config ADD KEY idx_model_project_type (project_id, model_type, enabled);