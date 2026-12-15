-- etl_flow.chat_session_key（ETL 画布 AI 对话）
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'etl_flow'
      AND COLUMN_NAME = 'chat_session_key'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE etl_flow ADD COLUMN chat_session_key VARCHAR(64) NULL COMMENT ''ETL 流程 AI 对话会话 Key'' AFTER source_session_key',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;