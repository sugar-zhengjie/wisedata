-- 关联 ETL 草案与 Buddy 会话，用于 FULL 跑完后自动续跑问数
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'etl_flow'
      AND COLUMN_NAME = 'source_session_key'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE etl_flow ADD COLUMN source_session_key VARCHAR(64) NULL COMMENT ''发起问数规划的会话 Key'' AFTER description',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;