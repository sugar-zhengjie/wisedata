-- =============================================================================
-- 慧数 WiseData — MySQL 数仓库 wise_data_dw 一键引导
-- =============================================================================
-- 前置：MySQL 8.0+。物理表（ODS/DWD/DWS 等）由应用运行时创建。
-- 在【本目录】执行：
--   mysql -u root -p < mysql-wise_data_dw-bootstrap.sql
--
-- 连接：wisedata.warehouse.url（application.yml）
-- 业务元数据请先执行：mysql-wise_data-bootstrap.sql
--
-- 命名规则：{layer}_{code}，例如 ods_order、dwd_order_clean、dws_order_daily
-- =============================================================================

CREATE DATABASE IF NOT EXISTS wise_data_dw DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE wise_data_dw;