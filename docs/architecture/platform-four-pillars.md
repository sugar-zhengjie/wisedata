# 慧数 WiseData 四大核心能力

## Unity Semantics

- 本体：`sem_entity` / `sem_metric` / `sem_dimension` + `sem_binding` 绑定物理数据集列
- API：`GET /api/unity/ontology`、`POST /api/unity/nl2sql`；**维护**见 `/api/semantic/*` 与前端「语义发现 / 指标 / 维度 / 绑定」
- 导入/同步数据集后 `SemanticDiscoveryService` 写 `DRAFT` + `origin=AUTO`，人工编辑后走治理发布
- 问数 Agent 下发 `unity_nl2sql` 事件；无语义 ~67% / 完整发布语义 ~92% 预估准确率（可接 Golden 实测替换）

## Data Quality

- 质量监控：选数据集 → 新建监控任务（全表或时间字段、手动 / ETL 完成后触发）→ 按中文模板加规则 → 告警订阅
- 规则按常见质量逻辑：缺失、数据量、取值不重复、整行重复、数值边界、允许取值、格式、长度、必须是数、字段关系、条件必填、最新时间、过期占比、时间不超前。强规则在关联 ETL 开跑前阻断，弱规则只告警
- `POST /api/quality/monitors/{id}/ai-apply`：自然语言生成规则，解析失败则不写入
- 剖析：`POST /api/quality/profile/{datasetId}?mode=SNAPSHOT|TIME_SERIES|INFERENCE`（KS、PSI）
- 异常：`POST /api/quality/anomaly/{datasetId}/enable` Schema 级自学习基线

## TC Catalog

- `GET /api/tc-catalog/overview` 汇总 Table / Volume / Model / External
- `GET /api/tc-catalog/lineage/graph` 图 + 列表双视图（基于 `cat_lineage_edge`）

## Agent 安全防护

- 双向 Guardrails、OBO、`PolicyEngine`、SQL 安全、限流、API Key Scope
- **三要素**：`TripleFactorGateService` — 不可信输入 + 状态改变 + 敏感数据 → `human_confirmation_required` 事件
- `GET /api/security/owasp-llm` OWASP LLM Top10 覆盖矩阵
