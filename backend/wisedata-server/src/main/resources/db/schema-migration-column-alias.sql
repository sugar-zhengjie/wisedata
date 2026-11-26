-- 历史库补列：全新安装时 schema.sql 已含 column_alias，本脚本自动跳过。
-- Run against business database (wise_data).

SET @col_exists := (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'ds_dataset_column'
      AND COLUMN_NAME = 'column_alias'
);

SET @ddl := IF(
    @col_exists = 0,
    'ALTER TABLE ds_dataset_column ADD COLUMN column_alias VARCHAR(256) NULL COMMENT ''import/display column name'' AFTER column_name',
    'SELECT ''column_alias already exists'' AS migration_status'
);

PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;