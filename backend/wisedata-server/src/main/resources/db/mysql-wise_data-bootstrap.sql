-- =============================================================================
-- 慧数 WiseData — MySQL 业务库 wise_data 一键引导（不修改子脚本，仅 SOURCE 汇总）
-- =============================================================================
-- 前置：MySQL 8.0+，客户端 mysql 在 PATH。
-- 在【本目录】执行：
--   mysql -u root -p < mysql-wise_data-bootstrap.sql
--
-- 数仓库请另执行：mysql-wise_data_dw-bootstrap.sql
-- 向量库请另执行：postgresql-bootstrap.sql
--
-- 若 ALTER 报「列已存在」，可忽略该条后单独补跑；全新库应一次通过。
-- =============================================================================

CREATE DATABASE IF NOT EXISTS wise_data DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE wise_data;

-- 1. 基础与语义
SOURCE schema.sql;
SOURCE schema-semantic.sql;

-- 2. 平台目录与会话
SOURCE schema-platform-catalog.sql;

-- 3. Harness 能力
SOURCE schema-harness-capabilities.sql;

-- 4. 四大能力扩展
SOURCE schema-platform-pillars-ext.sql;

-- 5. 多项目 / RAG chunk / Flow 审批
SOURCE schema-platform-project.sql;

-- 6. IAM
SOURCE schema-platform-iam.sql;

-- 7. M6 项目作用域与图谱
SOURCE schema-platform-m6-ext.sql;

-- 8. 语义发现 v3
SOURCE schema-semantics-v3.sql;

-- 9. AI Ready
SOURCE schema-platform-ai-ready.sql;

-- 10. Harness 评测 v2
SOURCE schema-harness-eval-v2.sql;

-- 11. 项目级模型配置
SOURCE schema-platform-model-project.sql;

-- 12. 可选列别名（全新库建议执行）
SOURCE schema-migration-column-alias.sql;