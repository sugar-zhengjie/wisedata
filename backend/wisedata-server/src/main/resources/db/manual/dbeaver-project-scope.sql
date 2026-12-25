-- =============================================================================
-- DBeaver / DataGrip 请用本文件（纯 ALTER，无 PREPARE，不会 1243）
-- 步骤：① 执行「检查」 ② 只对检查里出现的表，执行下面对应小节（可多选一起执行）
-- mysql 命令行请用：schema-migrations-v1.0.sql（project-scope-mysql-cli 小节）
-- =============================================================================

USE wise_data;

-- ① 检查（有结果 = 还缺 project_id）
SELECT t.TABLE_NAME AS need_migration
FROM information_schema.TABLES t
WHERE t.TABLE_SCHEMA = 'wise_data'
  AND t.TABLE_NAME IN (
    'ds_datasource', 'cat_volume', 'cat_table_asset', 'cat_model_asset',
    'cat_external_mirror', 'cat_lineage_edge', 'conversation_session',
    'platform_job', 'sem_discover_run', 'harness_eval_golden')
  AND NOT EXISTS (
    SELECT 1 FROM information_schema.COLUMNS c
    WHERE c.TABLE_SCHEMA = t.TABLE_SCHEMA
      AND c.TABLE_NAME = t.TABLE_NAME
      AND c.COLUMN_NAME = 'project_id');

-- ② 按表执行（已做过会 Duplicate column，可忽略）

-- --- ds_datasource ---
-- ALTER TABLE ds_datasource ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;
-- ALTER TABLE ds_datasource DROP INDEX uk_ds_name;
-- ALTER TABLE ds_datasource ADD UNIQUE KEY uk_ds_project_name (project_id, name);

-- --- cat_volume（无此表则跳过）---
-- ALTER TABLE cat_volume ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;
-- ALTER TABLE cat_volume DROP INDEX uk_volume_code;
-- ALTER TABLE cat_volume ADD UNIQUE KEY uk_volume_project_code (project_id, code);

-- --- cat_table_asset ---
-- ALTER TABLE cat_table_asset ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;

-- --- cat_model_asset ---
-- ALTER TABLE cat_model_asset ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;

-- --- cat_external_mirror ---
-- ALTER TABLE cat_external_mirror ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;

-- --- cat_lineage_edge ---
-- ALTER TABLE cat_lineage_edge ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;

-- --- conversation_session ---
-- ALTER TABLE conversation_session ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;
-- CREATE INDEX idx_conv_session_project ON conversation_session (project_id, updated_at);

-- --- platform_job ---
-- ALTER TABLE platform_job ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;
-- CREATE INDEX idx_platform_job_project ON platform_job (project_id, id);

-- --- sem_discover_run ---
-- ALTER TABLE sem_discover_run ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;
-- CREATE INDEX idx_sem_discover_project ON sem_discover_run (project_id, id);

-- --- harness_eval_golden ---
-- ALTER TABLE harness_eval_golden ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;
-- ALTER TABLE harness_eval_golden DROP INDEX uk_golden_code;
-- ALTER TABLE harness_eval_golden ADD UNIQUE KEY uk_golden_project_code (project_id, case_code);

-- ③ 验证（应全部有 project_id）
SELECT TABLE_NAME, COLUMN_NAME
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = 'wise_data'
  AND COLUMN_NAME = 'project_id'
  AND TABLE_NAME IN (
    'ds_datasource', 'cat_volume', 'conversation_session', 'platform_job',
    'sem_discover_run', 'harness_eval_golden')
ORDER BY TABLE_NAME;