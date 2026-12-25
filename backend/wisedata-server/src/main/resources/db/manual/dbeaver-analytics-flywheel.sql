-- =============================================================================
-- DBeaver / DataGrip：用本文件（无 PREPARE，避免 1064「near SET @sql」）
-- 命令行可重复执行请用：schema-migrations-v1.0.sql（analytics-flywheel 小节）
-- =============================================================================

USE wise_data;

-- ① 检查 gov_approval 是否已有 payload_json（无结果 = 已有列，可跳过下面 ALTER）
SELECT 'gov_approval.payload_json missing' AS need_migration
FROM information_schema.TABLES t
WHERE t.TABLE_SCHEMA = 'wise_data'
  AND t.TABLE_NAME = 'gov_approval'
  AND NOT EXISTS (
    SELECT 1 FROM information_schema.COLUMNS c
    WHERE c.TABLE_SCHEMA = t.TABLE_SCHEMA
      AND c.TABLE_NAME = t.TABLE_NAME
      AND c.COLUMN_NAME = 'payload_json');

-- ② 仅当上一步有行时，取消下一行注释并执行（已存在会 Duplicate column，可忽略）
-- ALTER TABLE gov_approval ADD COLUMN payload_json MEDIUMTEXT NULL;

-- ③ 飞轮表：从 schema-migrations-v1.0.sql 中 `schema-migration-analytics-flywheel` 小节逐段执行
-- （每条 CREATE / INSERT 单独 Ctrl+Enter；或 mysql source 整文件）