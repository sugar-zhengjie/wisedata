-- 将 default（project_id=1）下 ETL 临床试验业务术语复制到 project_id=2（可重复执行，按 term+agent_id 去重）
-- 复制后请在项目 2 下执行一次「术语重新向量化」（知识库页或 API），RAG 才能检索到新术语。

USE wise_data;

INSERT INTO biz_knowledge_term (
    project_id, term, definition, synonyms,
    dataset_id, column_name, table_name, agent_id, enabled,
    created_at, updated_at, metric_code, target_type, priority)
SELECT
    2,
    t.term,
    t.definition,
    t.synonyms,
    t.dataset_id,
    t.column_name,
    t.table_name,
    t.agent_id,
    t.enabled,
    t.created_at,
    t.updated_at,
    t.metric_code,
    t.target_type,
    t.priority
FROM biz_knowledge_term t
WHERE t.project_id = 1
  AND t.agent_id = 'etl'
  AND NOT EXISTS (
      SELECT 1
      FROM biz_knowledge_term x
      WHERE x.project_id = 2
        AND x.agent_id = t.agent_id
        AND x.term = t.term);

SELECT COUNT(*) AS project_2_etl_term_count
FROM biz_knowledge_term
WHERE project_id = 2 AND agent_id = 'etl';