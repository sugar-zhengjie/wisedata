-- AI Ready 扫尾：知识文档项目隔离 + Golden 用例
-- 依赖：先执行 schema-harness-eval-v2.sql（harness_eval_golden 表）

ALTER TABLE agent_knowledge_doc
    ADD COLUMN project_id BIGINT NOT NULL DEFAULT 1 AFTER id;
ALTER TABLE agent_knowledge_doc ADD KEY idx_agent_doc_project (project_id);

INSERT INTO harness_eval_golden (case_code, agent_type, user_prompt, expected_reply, min_similarity) VALUES
('warehouse.reuse_hint', 'ANALYTICS', '按已发布指标汇总销售', '复用', 0.45),
('warehouse.rag', 'ANALYTICS', '建仓 分层 dwd', 'ETL', 0.4),
('governance.etl_flow', 'GOVERNANCE', 'etl 流程审批', '审批', 0.45)
ON DUPLICATE KEY UPDATE enabled = 1;