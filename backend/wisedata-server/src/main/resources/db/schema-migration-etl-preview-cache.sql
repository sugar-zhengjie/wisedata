-- ETL 预览缓存：job_run 记录逻辑指纹
SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'etl_job_run' AND COLUMN_NAME = 'logic_graph_hash');
SET @sql := IF(@col = 0,
    'ALTER TABLE etl_job_run ADD COLUMN logic_graph_hash VARCHAR(32) NULL COMMENT ''预览时流程逻辑指纹'' AFTER created_at',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'etl_job_run' AND COLUMN_NAME = 'node_logic_hashes_json');
SET @sql := IF(@col = 0,
    'ALTER TABLE etl_job_run ADD COLUMN node_logic_hashes_json JSON NULL COMMENT ''各 nodeKey 逻辑指纹'' AFTER logic_graph_hash',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;