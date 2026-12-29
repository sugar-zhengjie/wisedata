-- mysql 客户端整文件 source，可重复执行（已有列自动跳过）
USE wise_data;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_report' AND COLUMN_NAME = 'provenance_json');
SET @sql := IF(@col = 0, 'ALTER TABLE bi_report ADD COLUMN provenance_json MEDIUMTEXT NULL AFTER sql_text', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'bi_report' AND COLUMN_NAME = 'compare_sql_text');
SET @sql := IF(@col = 0, 'ALTER TABLE bi_report ADD COLUMN compare_sql_text MEDIUMTEXT NULL AFTER provenance_json', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;