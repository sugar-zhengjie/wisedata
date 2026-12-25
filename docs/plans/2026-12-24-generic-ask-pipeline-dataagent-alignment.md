# 通用问数管线（DataAgent 对齐）Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use `superpowers:subagent-driven-development` or `superpowers:executing-plans` to implement task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将 Buddy/问数从「demo 题写死 Planner 链」改为 **通用 RAG + LLM 规划 → DSL → 校验 → 执行/入仓** 管线；与 [Spring AI Alibaba DataAgent](https://github.com/spring-ai-alibaba/DataAgent) 的运行时主流程对齐，并保留 WiseData 的语义层、治理、项目隔离与 Harness 工作流 UI。

**Architecture:** 用单一 **`AskCompilePipeline`**（首期可用顺序 Service，二期可迁 **Spring AI Alibaba StateGraph**，根 `pom.xml` 已有 `spring-ai-alibaba-graph-core`）替代 `AnalyticsExecutionService.resolveExplorePlan` 手写链。阶段顺序固定为：**意图（LLM）→ 证据/Schema/语义 RAG → 可行性 → Plan（LLM 产 `AnalyticsQuery`）→ DSL 静态校验 + 编译试跑 → 分支（入仓 ETL | 只读 SQL）→ 图表/报表/看板异步**。Buddy `AnalyticsDispatchPlannerImpl` 仅负责 **数仓分层就绪 + 用户确认入仓**，不再用 `SlotFiller`「未发布指标」拦截探索形态。

**Tech Stack:** Java 21, Spring Boot, Spring AI, `AiModelRegistry`, `HybridKnowledgeRetriever` / `SchemaVectorService`, `SemanticQueryCompiler` / `AnalyticsSqlCompiler`, Harness `WorkflowTraceService`, 现有 ETL Agent + `WarehousePlanOrchestrator`。

## Global Constraints

- 生产问数 **禁止** Agent/LLM **直出可执行 SQL 字符串**；LLM 只产 **结构化 DSL**（`AnalyticsQuery` / `ExplorePlan`），SQL 仅经 `SemanticQueryCompiler` / `AnalyticsSqlCompiler` / 白名单 `exploreSqlOverride` 校验后编译（延续 [`2026-03-18-analytics-trust-nl2dsl-p0-p2.md`](./2026-03-18-analytics-trust-nl2dsl-p0-p2.md)）。
- 所有检索结果必须 **∩ 项目白名单**（`projectId`、`DsDatasetColumn`、`SemMetric` 已 `PUBLISHED`）。
- **不得**在 `AnalyticsExecutionService` 新增「一题一类」Planner；医药 demo 金标迁入 **Flywheel Golden / Harness DSL Golden**。
- 主路径 HTTP **同步** 只到 `chart_spec` + `ask_trust`；**入仓、看板 compose** 保持 **@Async**，禁止 `workflow-steps` 轮询重复 `execute`。
- 新增配置走 `AnalyticsProperties` / `AskReadyProperties`；破坏性切换用 feature flag。

---

## 参考：DataAgent 运行时 vs WiseData 现状 vs 目标

| 阶段 | [DataAgent ARCHITECTURE](https://github.com/spring-ai-alibaba/DataAgent/blob/main/docs/ARCHITECTURE.md) | WiseData 现状（问题） | 目标（WiseData） |
|------|--------------------------------------------------------------------------------------------------------|----------------------|------------------|
| 意图 | `IntentRecognitionNode`（LLM） | `IntentRouter` 规则为主 | **`AskIntentService`**（LLM + 多轮 slots） |
| 检索 | `EvidenceRecall` → `QueryEnhance` → `SchemaRecall` → `TableRelation` | Schema RAG 仅在 SlotFiller 二段且需 `datasetId`；术语/指标检索分散 | **`AskEvidencePackBuilder`**：混合检索统一打包 |
| 可行性 | `FeasibilityAssessmentNode` | `AnalyticsReadinessService` 与 `plan()` 脱节；metricGate 误拦 | **`AskFeasibilityService`**：元数据+DSL 试编译 |
| 规划 | `PlannerNode` → `PlanExecutor` validate | 写死 `Ae* → ad_hoc → llm` | **`AskPlanService`**（LLM → `AnalyticsQuery`） |
| 人机 | `HumanFeedbackNode` | Buddy clarify / 建仓确认 | 复用 `WorkflowRunCoordinator` + optional interrupt |
| 执行 | SQL 语义校验 → 执行 → 报告 | `execute` OK；事件链重跑多 | 编译器校验 → 一次 `execute` → 异步报表 |
| 入仓 | （DataAgent 偏分析沙箱） | 与 `BiReportSaved` 纠缠 | **显式分支**：`requiresWarehouse` 才 ETL |

---

## 目标端到端流程（To-Be）

```mermaid
flowchart TD
  subgraph Entry["Harness / Analytics Agent"]
    MSG[用户问题 + session slots]
    MSG --> INTENT[1 AskIntentService LLM]
    INTENT -->|非分析| END0[其它 Agent]
    INTENT -->|分析| RAG[2 AskEvidencePackBuilder]
  end

  subgraph RAGDetail["2 检索（无 datasetId 先召回表）"]
    RAG --> R1[数仓表/列 SchemaVector 混合检索]
    RAG --> R2[业务术语 BizKnowledge 混合检索]
    RAG --> R3[已发布指标/维度 MetricCatalog]
    RAG --> R4[可选：QueryRewrite LLM 独立检索问句]
    R1 --> PACK[EvidencePack JSON]
    R2 --> PACK
    R3 --> PACK
    R4 --> PACK
  end

  PACK --> FEAS[3 AskFeasibilityService]
  FEAS -->|不可答| CLARIFY[澄清 / 缺表缺列 / 建议入仓]
  FEAS -->|可答| PLAN[4 AskPlanService LLM]
  PLAN --> DSL[5 AnalyticsQuery DSL]
  DSL --> VAL[6 AskDslValidator]
  VAL -->|失败| PLAN
  VAL -->|通过| BR{7 requiresWarehouse?}

  BR -->|是 + 用户/auto 确认| ETL[WarehousePlanOrchestrator / ETL Agent]
  BR -->|否| SQL[SemanticQueryCompiler / AnalyticsSqlCompiler]
  SQL --> EXEC[ReadOnlySqlExecutor]
  EXEC --> CHART[AnalyticsCharts + BiReportStore]
  CHART --> ASYNC[Async: 看板 / 可选入仓跟进]

  subgraph Buddy["Buddy 规划器（收窄）"]
    B1[仅：readiness 分层 + 入仓确认]
    B2[不再：metricGate / 重复 plan / SlotFiller 挡探索]
  end
```

---

## 文件地图（将创建 / 重点修改）

| 区域 | 新建 | 修改 / 退役 |
|------|------|-------------|
| 管线编排 | `AskCompilePipeline.java`, `AskCompileContext.java`, `AskEvidencePack.java` | `AnalyticsExecutionService.plan/ask` 委托管线 |
| 意图 | `AskIntentService.java`, `AskIntent.java`（DTO） | `IntentRouter` 保留兜底 |
| 检索 | `AskEvidencePackBuilder.java`, `AskSchemaRecallService.java`（表级召回） | 扩展 `AnalyticsRetrievalService`；用 `HybridKnowledgeRetriever` |
| 规划 | `AskPlanService.java`, `AskPlanPrompts.java` | **退役热路径**：`Ae*ExplorePlanner`；`LlmExplorePlanner` 合并入 `AskPlanService` |
| 校验 | `AskDslValidator.java`, `AskFeasibilityService.java` | 复用 `AnalyticsAskPreflightService`, `AnalyticsBoundaryGuard`, compiler dry-run |
| Buddy | — | `AnalyticsDispatchPlannerImpl`：删 metricGate 探索拦截；`metricResolved` 认 DSL ready |
| 入仓分支 | `AskWarehouseBranch.java` | `AskWarehouseEtlFollowUpService` 仅 `requiresWarehouse=true` |
| 观测 | `AskPipelineTrace`（或扩展现有 `AskExploreTraceLog`） | `WorkflowTraceService` span 与 DataAgent 节点名对齐 |
| 配置 | — | `AnalyticsProperties`: `askPipelineV2`, 各阶段 timeout |
| 测试/Golden | `AskCompilePipelineTest`, `pharma-demo-ods` golden | `FlywheelGoldenRun` / Harness DSL golden |
| 文档 | 本 plan | `docs/architecture/warehouse-ask-build.md` 更新 As-Is → To-Be |

---

## Epic A — 开关与退役写死探索链（P0，1–2 天）

**交付：** 默认走新管线；旧链仅 `analytics.ask-legacy-explore-planners=true` 时启用。

- [ ] **A-1** `AnalyticsProperties` 增加 `askPipelineV2`（默认 `false` → 灰度后再改 `true`）、`legacyExplorePlanners`。
- [ ] **A-2** 抽出 `LegacyExplorePlannerChain`（把现有 `resolveExplorePlan` 移入），`AnalyticsExecutionService.plan` 在 `askPipelineV2` 时调用 `AskCompilePipeline`。
- [ ] **A-3** 删除或 `@Deprecated` 在多处重复的 `Ae*ExplorePlanner.matches` 用于 Buddy门禁；统一用 `AskCompileContext.metricResolved()`。
- [ ] **A-4** 测试：`AskCompilePipelineTest` 启动 Spring 上下文 mock LLM，断言 **不再** 依赖 `AeSocArmExplorePlanner` bean 顺序。

**验收：** 配置 `askPipelineV2=true` 时，`resolveExplorePlan` 不会被调用（日志无 `[planner] HIT ae_soc_arm`）。

---

## Epic B — AskEvidencePackBuilder（P0，2–3 天）

**交付：** 给定问题，无需先验 `datasetId`，返回表、列、术语、指标候选与摘要文本（供 LLM）。

- [ ] **B-1** `AskSchemaRecallService`：对项目数仓层数据集列表做 **表级** 向量检索（扩展 `SchemaVectorService.search` 支持 `datasetId=null` + `layer=WAREHOUSE` 过滤）。
- [ ] **B-2** 表选中后，对 Top-N 表拉取 `DsDatasetColumn` + 列描述，形成 **catalog snippet**（复用 `LlmExplorePlanner.buildCatalog` 逻辑，搬到 builder）。
- [ ] **B-3** `HybridKnowledgeRetriever.retrieve`：`vectorType=TERM` / 业务知识；`TermResolutionService` 精确命中合并进 pack。
- [ ] **B-4** `MetricCatalogService.searchPublishedMetricHints` topK 进 pack。
- [ ] **B-5** 可选：**QueryRewrite** 单轮 LLM（参考 DataAgent `EvidenceRecallNode`）生成 `standaloneQuery` 再检索。
- [ ] **B-6** 输出 `AskEvidencePack`：`tables[]`, `columns[]`, `termHits[]`, `metricHints[]`, `evidenceText`（截断 token 预算）。

**验收：** 对 `QUESTIONS.md` Q5/Q6，pack 内同时出现 `adverse_events_raw` 与 `demographics_raw` 相关列（依赖 fixture 元数据已索引）。

---

## Epic C — AskIntentService + AskPlanService（P0，3–4 天）

**交付：** LLM 意图结构化；LLM 在 evidence 约束下产出 **唯一 JSON → `AnalyticsQuery`**。

- [ ] **C-1** `AskIntentService`：输出 `intent`（`ANALYTICS_QUERY` | `CLARIFY_FOLLOWUP` | `WAREHOUSE_BUILD` | `OTHER`）、`normalizedQuestion`、`requiresWarehouse` 初判。
- [ ] **C-2** `AskPlanService`：system prompt 规定字段与 `AnalyticsQuery` 对齐（`exploreQuery`, `adHocMeasures`, `dimensions`, `filters`, `datasetId`, `exploreSqlOverride` 仅当 compiler 允许时）；**禁止**自由 SQL 除非走 `exploreSqlOverride` 且经 validator。
- [ ] **C-3** 若 pack 中含 **唯一** 已发布 `metricCode` 且用户问的是标准指标 → 允许 plan 走 **语义层路径**（`metricCode` 非空，`exploreQuery=false`）。
- [ ] **C-4** 超时/重试：`AskPlanService` 与 DataAgent 类似，失败一次降 temperature 或缩小 catalog 再试。
- [ ] **C-5** 合并删除热路径 `LlmExplorePlanner`；逻辑迁入 `AskPlanService`。

**验收：** pharma Q4–Q6 在 **无** `Ae*ExplorePlanner` 时，`plan()` 返回可编译 `AnalyticsQuery`；Golden SQL 与现用例对比（Harness）。

---

## Epic D — AskFeasibilityService + AskDslValidator（P0，2 天）

**交付：** Plan 之后、execute 之前，静态+试编译门禁。

- [ ] **D-1** `AskDslValidator`：列名 ∈ 白名单；`datasetId` 属当前 project；`metricCode` 已发布；`exploreSqlOverride` 过 SQL 只读/parser 规则（现有 quality gate）。
- [ ] **D-2** `AskFeasibilityService`：无达标表/列 → `FEASIBILITY_MISSING_SCHEMA` clarify；readiness 仅在此阶段引用 **分层**（ODS/DWD），不再在 Buddy 最先执行。
- [ ] **D-3** **Dry-run compile**：`SemanticQueryCompiler.compile` / `compileExplore` 不执行，只拿 SQL；失败则回馈 LLM 一次（错误信息脱敏）。
- [ ] **D-4** 产出 `AnalyticsProvenance` 检索来源写入（延续 P0 可信计划）。

**验收：** 故意错列名 → 不执行 JDBC；返回澄清含「列 xxx 不在表 yyy」。

---

## Epic E — Buddy 规划器收窄 + 入仓分支（P1，2 天）

**交付：** Buddy 右侧流程与 DataAgent「可行性 → 可选 human → 执行」一致。

- [ ] **E-1** `AnalyticsDispatchPlannerImpl`：`tryMetricClarifyBeforeWarehouse` **移除**对探索形的 SlotFiller 依赖；改为调用 `AskCompilePipeline.planOnly` 或读 cache。
- [ ] **E-2** `requiresWarehouse` 仅当：意图/可行性判定 ODS 不可答 **且** 用户 slot `autoCreateWarehouse` 或显式建仓；否则 **禁止** `AskWarehouseEtlAfterChartListener` 自动建仓。
- [ ] **E-3** `prepareAnalyticsAgentRun` 只在「用户确认执行问数」时写 workflow；自动执行路径与 `AskReadyProperties.autoExecuteWhenReady` 对齐。
- [ ] **E-4** Human-in-the-loop：建仓计划沿用现有 confirm；问数 plan 可选 `humanFeedback`（二期 Graph interrupt）。

**验收：** ODS 探索题（pharma fixture）不发 ETL LLM；`pipeline skipped` 成常态且问数仍成功。

---

## Epic F — 执行与异步 BI（P1，1–2 天）

- [ ] **F-1** `AnalyticsExecutionService.ask`：`plan` → validate → **单次** `execute`；移除 explore 链重复 logic。
- [ ] **F-2** `BiChartService` / `WorkflowStepSync`：禁止无 chart 时全量 replay ask；仅读 `BiReport` 缓存。
- [ ] **F-3** `BuddyBiDashboardEventListener` 保持异步；compose 失败不拖垮主请求。

**验收：** 单次问数 POST `durationMs` 主要来自 1×LLM plan + 1×SQL；无二次 `analytics ask start`（同 question）。

---

## Epic G — StateGraph 可选升级（P2，3–5 天）

**交付：** 与 DataAgent 同构的节点图，便于 SSE 流式与 interrupt。

- [ ] **G-1** 新建模块或 `wisedata-core` 包 `com.wisedata.core.analytics.graph`：节点映射 Intent / Evidence / Feasibility / Plan / Validate / Execute / Report。
- [ ] **G-2** `HarnessDispatchPipeline` 问数路由可调用 `AskGraphService.stream`（SSE 复用 `ConversationController` stream）。
- [ ] **G-3** Prompt 外置表或 YAML（参考 DataAgent `user_prompt_config`），支持按项目覆盖。

**验收：** 工作流图节点名与 `WorkflowGraphView` 一致；支持 `interruptBefore` 澄清节点。

---

## Epic H — Golden 与医药 demo（持续）

- [ ] **H-1** `deploy/fixtures/pharma-demo-ods/QUESTIONS.md` 每题一条 Harness DSL golden（期望 DSL 字段 + SQL 快照）。
- [ ] **H-2** 原 `Ae*ExplorePlannerTest` 改为 golden 回归，不再注册为 Spring Bean 热路径。
- [ ] **H-3** Flywheel：记录 plan 失败原因分布（intent / rag empty / validate / execute）。

---

## 实施顺序建议

1. **A + B**（先能检索到表，砍掉写死链）  
2. **C + D**（LLM plan + 校验，替代 `LlmExplorePlanner` + `Ae*`）  
3. **E + F**（Buddy 与性能）  
4. **G + H**（图编排与长期质量）

## 风险与缓解

| 风险 | 缓解 |
|------|------|
| LLM plan 不稳定 | RAG 白名单 + dry-run + 一次修复重试；Golden 回归 |
| Schema 向量未索引 | 建仓/数据集变更发 `DatasetSchemaReindexEvent`（已有） |
| 与 DataAgent 完全对齐工作量大 | 首期 **Service 顺序管道** 等价节点；Graph 为 P2 |
| 语义层与探索并存 | Plan prompt 明确优先已发布 metric；探索仅无 metric 时 |

---

## 相关文档

- 仓库内可信问数：[`2026-03-18-analytics-trust-nl2dsl-p0-p2.md`](./2026-03-18-analytics-trust-nl2dsl-p0-p2.md)
- 四支柱语义：[`docs/architecture/platform-four-pillars.md`](../architecture/platform-four-pillars.md)
- 外部参考：[DataAgent README](https://github.com/spring-ai-alibaba/DataAgent) · [ARCHITECTURE.md](https://github.com/spring-ai-alibaba/DataAgent/blob/main/docs/ARCHITECTURE.md)