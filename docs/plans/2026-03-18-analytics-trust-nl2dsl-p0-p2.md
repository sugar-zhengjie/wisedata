# 问数可信 NL2DSL2SQL（P0–P2）Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use `superpowers:subagent-driven-development` or `superpowers:executing-plans` to implement task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让问数全链路可解释、可校验、可回归——NL 只产 `AnalyticsQuery` DSL，编译器产 SQL；检索/术语/指标/维度/schema 均有白名单与人机闭环；P1 增强检索与 DQ；P2 接入治理发布与数仓挂载门禁。

**Architecture:** 在现有 `AnalyticsSlotFiller` → `SemanticQueryCompiler` → `AnalyticsSqlCompiler` 主路径上扩展 **provenance（依据）**、**术语绑定**、**候选检索 ∩ 白名单**、**执行前 DQ 策略**；Harness 增加 **DSL Golden**；语义发布走 **治理审批**；指标绑定源表校验 **domain_id + layer**。

**Tech Stack:** Java 21, Spring Boot, MyBatis-Plus, Vue/React 前端（`frontend/` Ant Design），Harness `harness_eval_golden`，Pg 向量（schema/term），MySQL `wise_data`。

## Global Constraints

- 生产问数 **禁止** Agent 直写 SQL；SQL 仅来自 `SemanticQueryCompiler` / `AnalyticsSqlCompiler`。
- 所有语义对象问数可见性：`SemanticStatus.PUBLISHED` + 当前 `projectId`（已有 `AnalyticsBoundaryGuard` / compiler 校验保持）。
- 新增 DB 变更：独立 `schema-migration-*.sql` + 更新 `docs/DATABASE-MIGRATIONS.md` + `mysql-wise_data-bootstrap.sql` SOURCE（不删改历史 plan 文件）。
- 每个 Epic 完成后必须：`mvn -pl wisedata-core,wisedata-server -am test`（相关模块）+ 前端 `npm run build`（若动 UI）。
- 用户可见文案中文；degrade 使用现有 `AnalyticsDegradeCode`。

---

## 文件地图（将创建/重点修改）

| 区域 | 新建 | 修改 |
|------|------|------|
| DSL / 执行 | `AnalyticsProvenance.java`, `TermResolutionService.java`, `AnalyticsRetrievalService.java`, `AnalyticsAskPreflightService.java` | `AnalyticsExecution.java`, `AnalyticsExecutionService.java`, `AnalyticsSlotFiller.java` |
| 术语 | migration `biz_knowledge_term` 扩展 | `BizKnowledgeTerm.java`, `BusinessKnowledgeService.java`, `KnowledgeController.java` |
| Harness | `AnalyticsDslGoldenRunner.java`, migration golden 列或新表 | `HarnessEvalGolden.java`, `GoldenEvalRunner.java`, Harness UI 可选 |
| 治理 | `MetricPublishApprovalService.java` | `SemanticService.publishMetric`, `GovernanceService.java` |
| 数仓门禁 | `MetricSourceEligibilityService.java` | `SemanticService` / binding 保存、`DatasetService` |
| 前端问数 | `AskTrustPanel.tsx` | `EventCards.tsx`, `BuddyPage.tsx`, `KnowledgeTermsPage.tsx` |
| 文档 | — | `docs/architecture/warehouse-ask-build.md` 增补可信问数一节 |

---

## Epic P0 — 可信面板 + 术语绑定 + DSL Golden

### P0-1 问数依据（Provenance）与 UI 可信面板

**交付：** 每次成功问数展示：指标、数据集、维度/过滤、SQL、degrade、质量警告、是否 verified/RLS/必加过滤。

- [ ] **P0-1a DTO** 新建 `backend/wisedata-core/.../dto/AnalyticsProvenance.java`  
  字段建议：`metricId/code/name`, `datasetId/code/name`, `warehouseTable`, `dimensions`, `filters`, `timeColumn/grain/range`, `verifiedMatch`（exact/prefix/none）, `termHits[]`, `mandatoryFilterApplied`, `rowPoliciesApplied`, `compiledAt`.

- [ ] **P0-1b 组装** 在 `AnalyticsExecutionService.execute()` 成功分支与 `plan()` 的 clarify 分支填充 `AnalyticsExecution.provenance`（compiler 已有 dataset/metric 信息；plan 阶段记录 verified 命中类型）。

- [ ] **P0-1c Agent 事件** `AnalyticsAgentFacade` 增加 `ConversationEvent` type `ask_trust`，payload = provenance + sql + degradeCode（与现有 `unity_nl2sql` 并存，前端优先读 `ask_trust`）。

- [ ] **P0-1d 前端** 新建 `frontend/src/components/buddy/AskTrustPanel.tsx`；在 `EventCards.tsx` 渲染 `ask_trust`；折叠展示 SQL（默认折叠）、一键复制。

- [ ] **P0-1e API 类型** `frontend/src/api/types.ts` 增加 `AnalyticsProvenance`；Buddy 类型兼容。

- [ ] **P0-1f 测试** `AnalyticsExecutionServiceTest` 或扩展 `AnalyticsQueryCompilerTest`：mock 数据集列，断言 provenance.datasetId 非空。

**验收：** Workbench 问一句有指标的话 → 卡片出现「查询依据」；含指标名、表、SQL、无 degrade 时不报警。

---

### P0-2 业务术语 → 语义消解（仅白名单）

**现状：** `biz_knowledge_term` 已有 `dataset_id`, `column_name`；缺 **metric 映射** 与同义词结构化检索入槽。

- [ ] **P0-2a 迁移** `schema-migration-analytics-term-bind.sql`：  
  `ALTER biz_knowledge_term ADD metric_code VARCHAR(64) NULL`, `ADD target_type VARCHAR(16) DEFAULT 'COLUMN'`（`METRIC|COLUMN`）, `ADD priority INT DEFAULT 0`；索引 `(project_id, term)`。

- [ ] **P0-2b 实体/API** 更新 `BizKnowledgeTerm`、`KnowledgeTermRequest`、术语保存校验：  
  `METRIC` 时 `metric_code` 必须存在于已发布 `SemMetric`；`COLUMN` 时 `dataset_id+column_name` 必须在 `ds_dataset_column`。

- [ ] **P0-2c TermResolutionService** 新建服务：输入问句 + projectId → 输出 `List<TermHit>{termId, targetType, metricCode?, column?, span}`；匹配顺序：精确 term → synonyms JSON/逗号分隔 → 向量 topK（复用 `BusinessKnowledgeService.search`，**P1 再收窄**；P0 可用 list+contains）。

- [ ] **P0-2d 接入 SlotFiller** 在 `matchMetrics` / 维度匹配前：  
  - `METRIC` hit → 直接设 `metricCode`（若多个 clarify）  
  - `COLUMN` hit → 加入 filters/dimensions 候选（列必须在 subsequent `columnsKnown` 白名单）  
  记录 `provenance.termHits`。

- [ ] **P0-2e 术语管理 UI** `KnowledgeTermsPage`：表单项 `target_type`, `metric_code`（下拉已发布指标）, `dataset/列`。

- [ ] **P0-2f 测试** `TermResolutionServiceTest` + `AnalyticsSlotFiller` 带术语命中单测。

**验收：** 术语「销售额」绑定 metric `sales_amount` 后，问「看下销售额」无需整句包含官方 metric 中文名也能命中（或 clarify 唯一）。

---

### P0-3 Harness Analytics DSL Golden

**现状：** `harness_eval_golden` 仅 `expectedReply` 文本相似度，不适配 DSL。

- [ ] **P0-3a 迁移** `schema-migration-harness-analytics-golden.sql`：  
  `expected_dsl_json TEXT NULL`, `expected_sql_contains VARCHAR(512) NULL`, `eval_mode VARCHAR(16) DEFAULT 'REPLY'`（`REPLY|DSL|DSL_SQL`）。

- [ ] **P0-3b Runner** 新建 `AnalyticsDslGoldenRunner`（module `wisedata-harness` 或 `wisedata-server`）：  
  对 `agentType=ANALYTICS` 且 `eval_mode!=REPLY`：调用 `AnalyticsExecutionService.plan(question, null)` → JSON 比较 `metricCode,dimensions,filters,comparison`（忽略 sort/limit 或配置容忍）；可选 `compile()` 断言 SQL 包含片段。

- [ ] **P0-3c 接入 Eval API** 扩展 `HarnessEvalController` / `GoldenEvalRunner`：跑批报告 `passed/failed` + diff 字段。

- [ ] **P0-3d 种子用例** 在 `schema-platform-ai-ready.sql` 或新 seed 插入 5–10 条 golden（与 `AnalyticsQueryCompilerTest` 场景一致）。

- [ ] **P0-3e 前端 HarnessEvalPage** 列表展示 eval_mode；表单可编辑 `expected_dsl_json`（JSON 编辑器）。

- [ ] **P0-3f CI 文档** `docs/architecture/harness.md` 增补 DSL 评测说明。

**验收：** `POST /api/harness/eval/run`（或现有入口）对 ANALYTICS golden 返回 DSL 通过率；改坏 SlotFiller 后 CI 失败。

---

## Epic P1 — 检索收敛 + DQ 预检

### P1-1 Schema RAG 仅作候选 ∩ 列白名单

- [ ] **P1-1a AnalyticsRetrievalService** 封装：  
  `schemaCandidates(question, datasetId, topK)` → 调 `knowledgeApi.searchSchema` / core `SchemaVectorService`；  
  返回列名列表 **∩** `datasetService.listColumns(datasetId)`。

- [ ] **P1-1b SlotFiller** 当 `columnsKnown=true`：维度/过滤解析优先用 candidates 别名匹配；无命中再回退原规则。

- [ ] **P1-1c provenance** 增加 `schemaCandidatesUsed[]`。

- [ ] **P1-1d 测试** mock 向量返回非法列名，断言 DSL 不含该列。

**验收：** 向量检索到别的表的列时，编译仍失败或 clarify，不会进 SQL。

---

### P1-2 指标/术语向量检索项目+已发布范围

- [ ] **P1-2a** 术语向量检索 SQL/过滤加 `project_id` + `enabled=1`（已有 project 过滤则加强）。

- [ ] **P1-2b** 新建可选 `SemMetric` 向量索引（或 P0 先用 metric 名称内存匹配 + 术语）：  
  `MetricCatalogService.searchPublishedMetrics(q, topK)` 仅 `PUBLISHED`；SlotFiller `matchMetrics` 合并向量候选与字符串匹配，**多命中仍 clarify**。

- [ ] **P1-2c** 配置项 `wisedata.analytics.retrieval-top-k` 于 `AnalyticsProperties`。

**验收：** 草稿指标不会出现在问数候选；跨 project 术语不命中。

---

### P1-3 数据质量（DQ）问数预检与降级

- [ ] **P1-3a AnalyticsAskPreflightService** 读 `DqMonitor` / `DqCheckRun` 最近状态（`QualityMonitorService`）：  
  对 `datasetId` 返回 `BLOCK|WARN|OK` + 原因列表。

- [ ] **P1-3b 策略** `AnalyticsProperties`：`dqBlockOnFailedCheck`（默认 false），`dqWarnOnStaleHours`。  
  `plan()` 或 `execute()` 前：BLOCK → `CompileOutcome` 式失败 + `AnalyticsDegradeCode.DATA_QUALITY`；WARN → 写入 provenance + userMessage。

- [ ] **P1-3c UI** `AskTrustPanel` 展示 DQ 状态条；`analytics_degrade` 已有则复用。

- [ ] **P1-3d 测试** `AnalyticsAskPreflightServiceTest` mock 失败 run。

**验收：** 数据集关联 monitor 最近一次 FAIL，问数显示警告或拒绝（按配置）。

---

## Epic P2 — 治理发布 + 数仓挂载门禁

### P2-1 指标发布审批（治理闭环）

- [ ] **P2-1a 流程** `MetricPublishApprovalService`：  
  `publishMetric` 改为：若 `wisedata.governance.metric-publish-approval=true`，则创建 `GovernanceApproval`（类型 `METRIC_PUBLISH`），状态 DRAFT 指标保持；审批通过后回调 `SemanticService.publishMetric` 原逻辑。

- [ ] **P2-1b** 扩展 `GovernanceApprovalsPage`：展示 metric 名、SQL 预览链接（调 `MetricSqlPreviewService`）。

- [ ] **P2-1c** 发布成功触发 **P0-3 DSL Golden** 子集回归（可选异步 PlatformJob）。

- [ ] **P2-1d 测试** 审批拒绝时 metric 仍为 DRAFT；通过后 PUBLISHED。

**验收：** 开开关后点发布进入审批；审批通过后问数可见该指标。

---

### P2-2 指标源表数仓挂载门禁

- [ ] **P2-2a MetricSourceEligibilityService** 规则（可配置 severity）：  
  - `ds_dataset.domain_id IS NOT NULL`  
  - `layer IN ('DWD','DWS','ADS','DIM')`（ODS 仅配置允许时）  
  - 可选：`dw_data_domain` 存在  
  用于 **保存 binding / 发布 metric** 时校验 `source_dataset_id` 与 binding.dataset_id。

- [ ] **P2-2b** `MetricModelValidator.validateForPublish` 调用 eligibility；失败信息中文可展示在指标页。

- [ ] **P2-2c 数仓规划页** 矩阵行点击跳转数据集列表筛选 `domain_id` 空 → 提示挂载（与既有规划 UX 衔接）。

- [ ] **P2-2d** `DatasetsPage` 支持编辑 `domainId`（若尚无则本 Epic 增加 `DatasetRequest.domainId` + 下拉域）。

- [ ] **P2-2e 测试** `MetricSourceEligibilityServiceTest`。

**验收：** 未挂 `domain_id` 的 DWD 表不能发布绑定到该表的指标；挂上后可通过。

---

## 推荐实施顺序（跨 Epic）

```text
P0-1 Provenance + UI
  → P0-2 术语绑定
  → P0-3 DSL Golden（可与 P0-2 并行）
  → P1-1 Schema 候选
  → P1-2 指标检索范围
  → P1-3 DQ 预检
  → P2-2 数仓门禁（先打通 domain_id UI，发布门禁依赖）
  → P2-1 治理审批
```

预计 **3–4 个迭代**：P0 一周、P1 一周、P2 一周（含联调与文档）。

---

## 联调 / 回归清单

- [ ] Workbench：新问句、追问、verified 确认、跨项目拒识、degrade 展示
- [ ] 术语页 CRUD + 问数命中
- [ ] Harness DSL golden 全绿
- [ ] 指标发布（审批开/关）、无 domain 数据集发布失败
- [ ] IAM 非管理员仅看菜单子集问数仍正常

---

## 非目标（本计划不做）

- 自由 NL2SQL 旁路生产化
- 自动改 DSL 的 LLM 主槽位（维持规则+术语+检索候选；LLM 仅 Harness 评测回复模式）
- 删除历史 `bi_report.saved_user_id` 外链约束

---

## 参考代码锚点

- 计划主链：`AnalyticsExecutionService`, `AnalyticsSlotFiller`, `SemanticQueryCompiler`, `AnalyticsAgentFacade`
- Verified：`VerifiedQueryService`, `bi_verified_query`
- 质量门：`AnalyticsQualityGate`, `DatasetProfileService`
- 术语：`BizKnowledgeTerm`, `BusinessKnowledgeService`
- Golden：`HarnessEvalGolden`, `SemanticFidelityService`