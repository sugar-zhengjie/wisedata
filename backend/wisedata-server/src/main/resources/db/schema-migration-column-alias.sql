-- Add column alias for import/display name vs physical warehouse column name.
-- Run against business database (wise_data).

ALTER TABLE ds_dataset_column
    ADD COLUMN column_alias VARCHAR(256) NULL COMMENT 'import/display column name' AFTER column_name;
