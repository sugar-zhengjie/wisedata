# AI Ready 自检（慧数 WiseData）

| 维度 | 状态 | 实现要点 |
|------|------|----------|
| 语义与指标 | ✅ | Unity 语义、ODS 发现、`project_id` |
| 分层数仓 | ✅ | ODS→DWD/DWS/ADS、复用 plan、审批后 FULL |
| 混合 RAG | ✅ | `knowledge_chunk`、BM25+向量+RRF、LLM/词重叠 Rerank |
| 知识摄取 | ✅ | 文档/术语/Schema 经 `KnowledgeChunkStore` 写 chunk+向量 |
| 可答性门控 | ✅ | `wisedata.ask.*` 置信度、弱 RAG 澄清、`data_quality_low_confidence` 事件 |
| 治理与安全 | ✅ | RBAC、Flow 审批、Harness 护栏 |
| 评测 | ✅ | `harness_eval_golden` 含问数/审批用例；`POST /api/harness/eval/golden/run` |
| 可观测 | ✅ | `/api/warehouse/rag/debug`、`/api/harness/rag/debug` |
| 多轮对话 | ✅ | 近 10 条入 LLM；超长滚动摘要；RAG query 扩展（见 conversation-context.md） |
| 数仓 DDL（可选） | ⚙️ | `wisedata.warehouse.allow-ddl-alter=true` 时字段设计可 ADD COLUMN |

## 迁移（按序）

1. `schema-platform-project.sql`
2. `schema-platform-iam.sql`
3. `schema-platform-m6-ext.sql`
4. `schema-platform-ai-ready.sql`
5. `schema-harness-eval-v2.sql`

## 配置建议

```yaml
wisedata:
  ask:
    min-confidence-for-exec: 0.55
    require-rag-evidence-for-build: true
  rag:
    hybrid:
      llm-rerank-enabled: true
  warehouse:
    allow-ddl-alter: false   # 生产谨慎开启
```

RERANK 模型可在「模型配置」中增加类型为 `RERANK` 的 Chat 兼容端点；未配置时退回默认 CHAT，再退回词重叠 Rerank。