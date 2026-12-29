-- =============================================================================
-- DBeaver：补 bi_report.provenance_json / compare_sql_text（按检查结果只执行缺的那条）
-- mysql 客户端可重复整文件执行：manual/bi-report-provenance-mysql-cli.sql
-- =============================================================================

USE wise_data;

-- ① 检查（无结果 = 该列已有）
SELECT 'provenance_json' AS missing_column
FROM information_schema.TABLES t
WHERE t.TABLE_SCHEMA = 'wise_data' AND t.TABLE_NAME = 'bi_report'
  AND NOT EXISTS (
    SELECT 1 FROM information_schema.COLUMNS c
    WHERE c.TABLE_SCHEMA = t.TABLE_SCHEMA AND c.TABLE_NAME = t.TABLE_NAME
      AND c.COLUMN_NAME = 'provenance_json');

SELECT 'compare_sql_text' AS missing_column
FROM information_schema.TABLES t
WHERE t.TABLE_SCHEMA = 'wise_data' AND t.TABLE_NAME = 'bi_report'
  AND NOT EXISTS (
    SELECT 1 FROM information_schema.COLUMNS c
    WHERE c.TABLE_SCHEMA = t.TABLE_SCHEMA AND c.TABLE_NAME = t.TABLE_NAME
      AND c.COLUMN_NAME = 'compare_sql_text');

-- ② 仅对上一步有结果的列，取消对应一行注释并执行（勿两条一起跑若列已部分存在）

-- ALTER TABLE bi_report ADD COLUMN provenance_json MEDIUMTEXT NULL AFTER sql_text;
-- ALTER TABLE bi_report ADD COLUMN compare_sql_text MEDIUMTEXT NULL AFTER provenance_json;