-- =============================================================================
-- 慧数 WiseData — MySQL 业务库 wise_data 一键安装（v1.0 封板）
-- =============================================================================
-- 前置：MySQL 8.0+；在本目录执行：
--   mysql -u root -p < mysql-wise_data-bootstrap.sql
--
-- 数仓：mysql-wise_data_dw-bootstrap.sql
-- 向量：postgresql-bootstrap.sql（先 createdb wise_data_vector）
--
-- 重头安装：DROP DATABASE wise_data; 再执行本脚本。
-- 旧库升级：只跑 schema-migrations-v1.0.sql（见 docs/DATABASE.md）
-- =============================================================================

CREATE DATABASE IF NOT EXISTS wise_data DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE wise_data;

SOURCE schema-wise_data-base.sql;
SOURCE schema-migrations-v1.0.sql;