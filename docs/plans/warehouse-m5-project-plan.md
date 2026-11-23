# 慧数 WiseData — 问数驱动分层数仓与 M5 交付计划

**版本**：1.0  
**状态**：已确认  
**产品**：慧数 WiseData（`wisedata.*`）

---

## 决策记录（已定稿）

| 项 | 决策 |
|----|------|
| 物理数仓隔离 | **表名前缀**：`{projectCode}_{layer}_{code}`（小写）；单库 MySQL，不按项目分库 |
| 逻辑数据集 | `ds_dataset.code` 不含项目前缀；唯一键 `(project_id, code)` |
| 多项目 | 全业务表 `project_id`；API Header `X-Project-Id` / `X-Project-Code` |
| Flow 审批 | **MVP 必做**；`FULL` 运行仅 `APPROVED`；`PREVIEW` 可不要求审批（可配置） |
| Flow 改图 | **逻辑变更 → `DRAFT` + 须重审**；仅 name/description/画布坐标 → 可保持 `APPROVED` |
| 待审时改图 | 回 **`DRAFT`**，原 `gov_approval` 置 **`CANCELLED`** |
| ODS 语义 | 入 ODS 自动发现实体/指标/维度/绑定；同项目同 `code` **不重复**创建 |
| RAG | **向量 + BM25 混合检索**；分片入库生成 **summary**；Recall → **Rerank** → 注入上下文 |
| 交付线 | **M5**（分层+血缘+复用+问数闭环+审批+清洗智能+前端+Golden+文档+RAG） |

---

## 1. 目标与 M5 验收（DoD）

1. 多项目：API/Agent/RAG 仅能见当前 `project_id` 数据。  
2. ODS 导入/sync 后：自动语义草案（实体+基础指标+维度+绑定）；去重 `(project_id, code)`。  
3. ETL 节点配置 `target_layer` 执行后：每层 `ds_dataset` + 自动 `cat_lineage_edge`。  
4. `WarehouseReuseService` 项目内混合 RAG 复用 DWD/DWS/ADS。  
5. Buddy：澄清 → plan → Flow 草案 → **提交审批** → FULL 运行 → 答题。  
6. 未 `APPROVED` 的 Flow **禁止 FULL**。  
7. 清洗：规划层 REUSE/PARTIAL；节点 SKIP + DQ 证据。  
8. 前端：项目切换、分层数据集、血缘、审批状态、Buddy 事件。  
9. Golden + 文档齐全。  
10. RAG：混合检索可调试；Rerank 读 summary；无业务路径单向量裸调。

---

## 2. 表名与数仓规范

### 2.1 物理表

```
{projectCode}_{layer}_{code}
```

- `projectCode` = `platform_project.code`（MVP 建仓后禁止修改 `code`，或仅未建仓前可改）  
- 示例：`sales_ods_order`、`sales_dwd_order`、`sales_dws_order_daily`

实现：扩展 `WarehouseTableNaming.tableName(projectCode, layer, code)`；`SqlIdentifierValidator` 校验长度（≤64）。

### 2.2 元数据

- `ds_dataset.storage_ref` = 上表全名  
- `layer` ∈ `ODS | DWD | DWS | DIM | ADS`  
- 血缘 ref：`dataset:{id}`、`table:{storage_ref}`、`flow:{id}/node:{key}`

---

## 3. 多项目模型

### 3.1 新表

- `platform_project`（id, code, name, enabled, remark, …）  
- `platform_project_member`（project_id, principal_id, role: OWNER/DEV/ANALYST/VIEWER）— 可选 MVP

### 3.2 `project_id` 挂表（NOT NULL + 索引）

`ds_*`、`etl_*`、`cat_*`、`sem_*`、`gov_approval`、`conversation_session`、相关 `platform_job` / `ingest_job`、`knowledge_chunk`。

唯一键示例：`UNIQUE(project_id, code)` on `ds_dataset`、`sem_metric` 等。

### 3.3 上下文

- `ProjectContextHolder` + Filter；Mapper 默认 `eq(project_id)`  
- Harness session slot：`activeProjectId`  
- 向量 metadata：`projectId`、`layer`、`datasetId`、`chunkId`

### 3.4 迁移

- 默认项目 `id=1, code=default`，历史数据 backfill。

---

## 4. Flow 状态机与审批

### 4.1 状态

```text
DRAFT → SUBMITTED → PENDING_APPROVAL → APPROVED | REJECTED
```

`etl_flow` 字段：`project_id`, `status`, `submitted_by`, `approved_by`, `approved_at`, `logic_graph_hash`（可选）。

### 4.2 改图规则

| 当前 | 操作 | 结果 |
|------|------|------|
| APPROVED | 改 nodes/edges/prompt/input_refs/target_layer/output_code/output_dataset_id | → **DRAFT**，须重审 |
| APPROVED | 仅 flow/node name、description、position_x/y | 保持 **APPROVED** |
| PENDING_APPROVAL | 任意逻辑改图 | → **DRAFT**，审批 **CANCELLED** |
| DRAFT/REJECTED | 改图 | 保持 **DRAFT** |

逻辑 hash：对节点/边业务字段计算；`FlowService.saveFlow` 时对比。

### 4.3 治理

- `gov_approval.target_type = etl_flow`  
- `GovernanceService.decide` 通过 → `flow.status = APPROVED`  
- `FlowService.runJob(FULL)` 校验 `status == APPROVED`

### 4.4 配置

```yaml
wisedata:
  etl:
    require-approval-for-full: true
    reapproval-on-graph-change: true
    allow-preview-without-approval: true
```

---

## 5. 项目级语义（本体 / 指标 / 维度）

### 5.1 概念

- **本体**：`sem_entity` + `sem_property`  
- **指标/维度**：`sem_metric` / `sem_dimension` + `sem_binding`  
- **语义模型**：项目内实体–属性–指标–维度–数据集绑定图（API 聚合）

### 5.2 ODS 自动发现

**触发**：CSV/Excel/ODS sync 成功、`DatasetSemanticDiscoverHook`、ODS 层 `LayerDatasetRegistrar` 后（统一入口）。

**规则**：

- 查找/创建：`(project_id, code)`  
- 数值列 → 指标草案；非数值 → 维度；`ensureDatasetEntity` 项目内 code  
- 已存在同 code：**不 insert**；仅 **upsert binding**（若未绑过）  
- 不自动 `PUBLISHED`；问数仅用已发布语义  

**配置**：`wisedata.semantic.ods-auto-discover=true`；高层可选仅 reindex、不扩指标。

---

## 6. 问数建仓闭环（架构）

```text
用户问数 → Harness → WarehouseAskOrchestrator
  → Hybrid RAG（术语+Schema+语义，project 内）
  → SemanticClarify（低置信）
  → WarehouseReuseService → REUSE | PARTIAL | FULL
  → REUSE → Analytics 答题
  → PARTIAL/FULL → FlowDraftGenerator → saveFlow(DRAFT) → 用户审改
  → submit → PENDING → 审批 → APPROVED → FULL run
  → LayerDatasetRegistrar + Lineage + reindex
  → Analytics 答题
```

**Agent 分工**：Orchestrator 规划；ETL 执行；Analytics 答题；Semantic 口径；Governance 审批；Catalog/Multimodal 按需。

**清洗 RAG**：规划阶段决定复用/从哪层建；节点阶段 ETL Agent + DQ 决定洗哪些列或 SKIP。

---

## 7. 分阶段与里程碑

| 阶段 | 内容 | 里程碑 |
|------|------|--------|
| **M0** Phase 0 | project 表、Context、迁移、表名前缀 | 两项目数据互不可见 |
| **M1** Phase 1+2 | LayerDatasetRegistrar、血缘、ODS 语义去重 | DWD 入册+lineage；ODS 二次发现不重复 metric |
| **M2** Phase 3 | WarehouseReuseService（project + Hybrid RAG） | plan REUSE/PARTIAL |
| **M3** Phase 4+5 | Flow 审批+草案、问数编排、Buddy 事件 | 未审不可 FULL；端到端问→审→跑→答 |
| **M4** Phase 6 | ETL SKIP、DQ 注入 | 复用 DWD 少洗 |
| **M5** Phase 7+8 | 前端、Golden、文档 | DoD 1–10 全过 |

**工期（1 全栈）**：约 9–10 周；2 人并行约 6–7 周。

**实施顺序**：M0 → M1（分层+ODS 语义）→ PR2 审批 与 PR5 复用可并行 → M3 问数编排 → M4/M5。**问数编排（M3）前须完成 RAG-1～RAG-4。**

---

## 8. PR 拆分

| PR | 内容 |
|----|------|
| PR1 | `platform_project` + ProjectContext + `ds_dataset.project_id` + 表名前缀 |
| PR2 | `etl_flow` status + approval + run gate + 改图 hash |
| PR3 | LayerDatasetRegistrar + LineageRecorder |
| PR4 | SemanticDiscovery `(project_id, code)` + ODS 策略 |
| PR5 | WarehouseReuseService |
| PR6 | FlowDraftGenerator + draft-from-plan API |
| PR7 | WarehouseAskOrchestrator + Clarify + Harness events |
| PR8 | ETL SKIP + DQ |
| PR9 | 前端项目/分层/审批/Buddy |
| PR10 | Golden + 架构文档 |
| **PR-RAG** | 见第 12 章 RAG-1～RAG-6 |

---

## 9. 关键 API

```text
GET/POST  /api/projects
GET       /api/datasets?layer=
POST      /api/warehouse/plan
POST      /api/etl/flows/draft-from-plan
POST      /api/etl/flows/{id}/submit
POST      /api/governance/approvals/{id}/decide
POST      /api/etl/flows/{id}/run?mode=FULL|PREVIEW
POST      /api/semantic/discover/{datasetId}
GET       /api/semantic/ontology
GET       /api/catalog/lineage/graph?root=
GET       /api/harness/rag/debug?query=   # DEV：vector/bm25/rerank 分路
```

---

## 10. 风险

| 风险 | 缓解 |
|------|------|
| 表名超 64 字符 | 限制 projectCode/code 长度 |
| 审批阻塞演示 | 测试项目 + preview；生产 strict |
| 跨 project 泄露 | ScopeInterceptor + 集成测试 |
| 指标膨胀 | ODS 自动、高层仅 binding |
| MySQL FULLTEXT 中文 | ngram/ik 或 code 英文+comment 中文双字段 |
| 摘要 LLM 成本 | Schema/术语规则摘要；长文档才 LLM |

---

## 11. 相关文档（随实施补充）

- `docs/architecture/multi-project.md`  
- `docs/architecture/warehouse-layers.md`  
- `docs/architecture/warehouse-ask-build.md`  
- `docs/architecture/harness.md`（RAG 段落更新）  
- `docs/BRANDING.md`

---

## 12. RAG 规范：混合检索 + 分片摘要 + Rerank（M5 必做）

### 12.1 原则

| 要求 | 说明 |
|------|------|
| **混合检索** | 凡平台 RAG（问数规划、语义澄清、ETL 清洗、Schema/术语/文档）**禁止**单向量；必须 **向量 + BM25** 融合 |
| **项目隔离** | 检索带 `project_id`（及 `vectorType`、`layer` 等）过滤 |
| **分片摘要** | 每个 chunk **入库时**生成 `summary`；**Rerank 主读 summary**，必要时懒加载 `content` |
| **两阶段** | Recall（混合 TopN）→ **Rerank（TopK）** → `knowledgePack` / Agent prompt |

### 12.2 适用范围

| 场景 | 索引源 | vectorType |
|------|--------|------------|
| 业务术语 | `biz_knowledge_term` | `BUSINESS_TERM` |
| 知识文档 | `agent_knowledge_doc` 分片 | `AGENT_DOC` |
| 表/列 Schema | `ds_dataset` / ETL 节点 | `TABLE_SCHEMA` / `COLUMN` |
| 语义对象 | 指标/维度/实体描述 | `SEMANTIC`（可选） |
| 问数建仓 | `WarehouseReuseService` | 上列 + layer 元数据 |
| ETL 节点 | `EtlCleanAgent` / `QueryClarifyNormalizeAgent` | 同上 |

统一入口：**`HybridKnowledgeRetriever`**（`wisedata-core/knowledge` 或 `wisedata-harness/knowledge`），逐步替代直接 `AgentVectorStoreService.similaritySearch`。

### 12.3 数据模型

**MySQL `knowledge_chunk`**：

```text
id, project_id, vector_type, source_type, source_id, chunk_no,
content TEXT,
summary VARCHAR(1024),
content_hash, metadata_json,
created_at, updated_at,
FULLTEXT(summary, content)
```

**PgVector**（`agent_vector_store`）metadata 必填：`projectId`, `vectorType`, `chunkId`, `sourceId`, `summary`。

**BM25**：MVP 使用 **MySQL FULLTEXT** on `knowledge_chunk`（按 `project_id` 过滤）；后续可迁 OpenSearch。

### 12.4 入库管线

```text
原文 → 分片 → SummaryExtractor → 写 knowledge_chunk → upsert 向量
```

| 类型 | 摘要策略 |
|------|----------|
| Schema/列 | 规则模板（表/列/类型/comment） |
| 术语 | term + definition 截断 |
| 长文档 | LLM 一句摘要或 fallback 前 200 字 |

```yaml
wisedata:
  rag:
    hybrid:
      enabled: true
      vector-top-k: 40
      bm25-top-k: 40
      fuse-top-k: 30
      rerank-top-k: 8
      rrf-k: 60
    summary:
      max-length: 280
      llm-for-agent-doc: true
```

### 12.5 混合检索（RRF）

1. 向量：`similaritySearch(query, vectorTopK, {projectId, vectorType})`  
2. BM25：`KnowledgeChunkMapper.bm25Search(projectId, query, bm25TopK)`  
3. 按 `chunkId` **RRF** 融合 → `fuseTopK`  
4. **Rerank**：query + 候选 **summary** → `RERANK` 模型（实现 `AiModelRegistry.getRerankModel()`）→ `rerankTopK`  
5. 返回 `RankedChunk`（summary、content 懒加载、score、channel）

### 12.6 Rerank 契约

- 输入以 `summary` 为主；缺失则 `content` 前 512 字并标记 `summary_fallback`  
- 证据写入 Harness trace / eval  
- Golden：固定 query 的 Top1 `chunkId`

### 12.7 PR-RAG 任务

| 子项 | 内容 |
|------|------|
| RAG-1 | `knowledge_chunk` + SummaryExtractor + 摄取改造 |
| RAG-2 | BM25 + `HybridKnowledgeRetriever` + RRF |
| RAG-3 | `AiModelRegistry` RERANK + `RerankService` |
| RAG-4 | `HarnessKnowledgeService.buildKnowledgePack` 走混合检索 |
| RAG-5 | Reuse/ETL/Semantic 检索委派 Hybrid |
| RAG-6 | `GET /api/harness/rag/debug`（DEV） |

### 12.8 RAG 验收

1. debug API 可对比 vector / bm25 / 融合 / rerank 分路  
2. BM25 命中精确表名/术语；向量命中口语问法  
3. 候选均有 `summary`；Rerank 日志使用 summary  
4. 跨 project 不泄露  
5. 业务代码无裸 `similaritySearch`（评审或 ArchUnit）

---

## 13. 现状差距（实施基线）

| 能力 | 现状 |
|------|------|
| 向量检索 | `KnowledgeChunkStore` + pgvector |
| BM25 | `HybridKnowledgeRetriever` + RRF |
| Rerank | LLM Rerank（RERANK/CHAT）+ 词重叠回退 |
| 分片摄取 | 文档/术语/Schema → `knowledge_chunk`，`project_id` |
| project_id | 知识文档与指标列表按项目过滤 |
| Flow 审批 | FULL 需审批；改图回 DRAFT |
| 分层登记 | persist + 复用 plan |
| ETL 对话 | 问数建仓 + Flow 草稿（低置信度门控） |

---

**维护**：需求变更时更新本节「决策记录」与版本号。

---

## 实施进度（滚动）

| PR | 状态 | 说明 |
|----|------|------|
| PR1 多项目 | 已落地 | `platform_project`、`ProjectContextFilter`、`X-Project-*`、表名 `{project}_{layer}_{code}` |
| PR2 Flow 审批 | 已落地 | `status`、submit、FULL 闸门、逻辑 hash 改图回 DRAFT、`gov etl_flow` |
| PR3 分层登记 | 已落地 | `LayerDatasetRegistrar`、`LineageRecorder`、节点 `target_layer` / `output_dataset_code` |
| PR4 ODS 语义 | 部分 | `project_id` 去重指标/维度/实体 |
| PR-RAG | 已落地 | Hybrid+BM25+LLM/重叠 Rerank；术语/文档/Schema→`knowledge_chunk`；`/harness/rag/debug` |
| PR5 | 已落地 | `WarehouseReuseService`、`/api/warehouse/plan` |
| PR6 | 已落地 | `FlowDraftGenerator`、`/api/warehouse/flows/draft-from-plan` |
| PR7 | 已落地 | `WarehouseAskService`、`WarehouseAskBridge`、Buddy 分析类问句 |
| PR8 | 已落地 | `PASS`/同层 SKIP；DQ 仍走 EtlCleanAgent |
| PR9 | 已落地 | 顶栏项目切换、Flow 审批/状态、节点分层、Buddy 事件卡、数据集分层 Tab |
| PR10 | 已落地 | `WarehouseReuseServiceTest`、`FlowGraphLogicHasherTest`、架构文档 |