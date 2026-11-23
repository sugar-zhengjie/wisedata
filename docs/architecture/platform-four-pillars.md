# 慧数 WiseData 四大核心能力

## Unity Semantics

- 本体：`sem_entity` / `sem_metric` / `sem_dimension` + `sem_binding` 绑定物理数据集列
- API：`GET /api/unity/ontology`、`POST /api/unity/nl2sql`；**维护**见 `/api/semantic/*` 与前端「语义发现 / 指标 / 维度 / 绑定」
- 导入/同步数据集后 `SemanticDiscoveryService` 写 `DRAFT` + `origin=AUTO`，人工编辑后走治理发布
- 问数 Agent 下发 `unity_nl2sql` 事件；无语义 ~67% / 完整发布语义 ~92% 预估准确率（可接 Golden 实测替换）

## Data Quality

- YAML 规则：`rules[].type` 支持 `null_rate` / `uniqueness` / `range` / `volatility` / `timeliness` / `custom_sql`
- `etlGate: true` 规则在 `DagExecutionEngine` 执行前阻断失败作业
- 剖析：`POST /api/quality/profile/{datasetId}?mode=SNAPSHOT|TIME_SERIES|INFERENCE`（KS、PSI）
- 异常：`POST /api/quality/anomaly/{datasetId}/enable` Schema 级自学习基线

## TC Catalog

- `GET /api/tc-catalog/overview` 汇总 Table / Volume / Model / External
- `GET /api/tc-catalog/lineage/graph` 图 + 列表双视图（基于 `cat_lineage_edge`）

## Agent 安全防护

- 双向 Guardrails、OBO、`PolicyEngine`、SQL 安全、限流、API Key Scope
- **三要素**：`TripleFactorGateService` — 不可信输入 + 状态改变 + 敏感数据 → `human_confirmation_required` 事件
- `GET /api/security/owasp-llm` OWASP LLM Top10 覆盖矩阵

```yaml
# 示例 DQ YAML（datasetId 按环境修改）
rules:
  - id: null_check
    type: null_rate
    datasetId: 1
    column: id
    threshold: 0.01
```