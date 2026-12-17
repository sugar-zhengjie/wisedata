-- 现有 wise_data 库补全 ETL 运行/预览相关列（可重复执行，建议在 wise_data 库下 SOURCE）
-- 用法（在 db 目录）:
--   mysql -u root -p wise_data < schema-migration-etl-runtime-all.sql

SOURCE schema-migration-etl-preview-cache.sql;
SOURCE schema-migration-etl-node-run-log.sql;
SOURCE schema-migration-etl-node-config-json.sql;