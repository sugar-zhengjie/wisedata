-- 节点执行摘要 run_log（可重复执行）
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'etl_node_run' AND COLUMN_NAME = 'run_log');
SET @sql := IF(@col = 0,
    'ALTER TABLE etl_node_run ADD COLUMN run_log TEXT COMMENT ''节点执行摘要（成功、复用、跳过原因等）'' AFTER error_log',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;