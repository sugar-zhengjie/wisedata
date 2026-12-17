SET @col := (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'etl_flow_node' AND COLUMN_NAME = 'node_config_json');
SET @sql := IF(@col = 0,
    'ALTER TABLE etl_flow_node ADD COLUMN node_config_json JSON COMMENT ''节点结构化规则（筛选/关联键等）'' AFTER prompt',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;