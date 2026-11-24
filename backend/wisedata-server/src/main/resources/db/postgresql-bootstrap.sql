-- =============================================================================
-- 慧数 WiseData — PostgreSQL 向量库 wise_data_vector 一键引导（\i vector-init.sql）
-- MySQL 请先执行：mysql-wise_data-bootstrap.sql、mysql-wise_data_dw-bootstrap.sql
-- =============================================================================
-- 前置：PostgreSQL 16 + pgvector（推荐镜像 pgvector/pgvector:pg16）。
--
-- 1. 建库（shell，非本文件）：
--      createdb -U postgres wise_data_vector
-- 2. 在【本目录】执行：
--      psql -U postgres -d wise_data_vector -f postgresql-bootstrap.sql
--
-- 连接配置：wisedata.pgvector.*（application.yml）
-- =============================================================================

\i vector-init.sql