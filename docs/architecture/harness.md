# Agent Harness 能力体系

Harness 是 **工程 / 问数 / 治理** 三条业务线共享的控制面，支撑「对话即交付」。

## 能力矩阵

| 能力 | 模块 | 说明 |
|------|------|------|
| 知识库 | `harness.knowledge` | SOP表 + 术语检索 + 语义/资产计数注入 `knowledgePack` |
| 上下文 | `harness.context` + `harness.conversation` | Session slots、**近 N 条对话**、**滚动摘要**、跨会话 `harness_agent_memory`（见 [conversation-context.md](conversation-context.md)） |
| 记忆 | `harness.memory` | 按 `principalId` 持久化偏好与决策 |
| Skill/Tools | `harness.skill` + `ToolGateway` | SkillRegistry 目录 + ToolHandler 统一网关 |
| 安全 | `harness.security` | 输入/输出 Guardrails、SQL 安全、意图校验、OBO |
| 评测 | `harness.eval` | `harness_agent_run` + `harness_token_usage`（API/ESTIMATE）+ Golden **REPLY 语义相似度** 与 **DSL/DSL_SQL**（`AnalyticsDslGoldenRunner` 对比 `AnalyticsExecutionService.plan`） |
| LLM | `harness.llm` | `HarnessPromptComposer` 注入 `knowledgePack`；各 Facade 经 `AgentLlmSupport` 调用 |

## 请求管线（`HarnessDispatchPipeline`）

1. **输入护栏**（OWASP LLM01 提示注入等）
2. **OBO** 解析 `principalId` 并绑定 session
3. **上下文** 合并 slots + 对话窗口/摘要 + 长期记忆
4. **意图路由** + **意图校验**
5. **知识注入** `knowledgePack`
5b. **建仓桥**（显式关键词：`WarehouseAskBridge`）或 **问数前规划器**（`AnalyticsDispatchPlanner`，见下）
6. Agent Facade 执行（问数：**Alibaba StateGraph** 或 legacy `ask()`，见下，互斥）
7. **输出护栏**（凭据样式打码）
8. **`HarnessAgentLoopRunner`**：`HarnessAgentChainService.maybeChainAfter` 执行问数返回中的 ETL 命令（`etl.materialize_draft` → 可选审批 → FULL）
9. **记忆回写** + **Eval 记录** + **`harness_token_usage` 落库**

## 问数前规划器（Analytics → 就绪 → ETL → 再问数）

面向普通问数（`IntentRouter` → `ANALYTICS`），在调用 `AnalyticsAgentFacade` 之前由 server 模块的 `AnalyticsDispatchPlannerImpl` 评估分层就绪度（`WarehouseReuseService` / `AnalyticsReadinessService`）：

| 就绪结果 | 行为 |
|----------|------|
| **REUSE** | 写入会话槽 `activeDatasetId`，继续问数 Facade |
| **CLARIFY** | 返回澄清 + 事件 `data_not_ready_plan` / `clarification_required` |
| **PARTIAL / FULL** | 事件 `warehouse_plan` + `data_not_ready_plan`，置信度达标时自动生成 ETL 草案（`flow_draft_ready`） |

显式「建仓/分层」类问句仍走 `WarehouseAskBridge`，与规划器共用 `WarehousePlanOrchestrator`。

## 问数 StateGraph（`AskWorkflowGraph`）

Harness **控制面不变**（上表 1–5、7–9）；`wisedata.analytics.ask-workflow-graph-enabled=true`（默认）时，问数 **仅**走 Graph，**不会**与 legacy `AnalyticsExecutionService.ask()` 并行执行同一轮（除非 `ask-workflow-graph-shadow=true` 做后台对比）。

### 代码位置

| 模块 | 类 / 配置 |
|------|-----------|
| `backend/agents/analytics-agent` | `AnalyticsAgentFacade` 入口分支；`AskWorkflowGraphFactory` 构图；`AskWorkflowGraphOrchestrator` 调用 `CompiledGraph`；`AskWorkflowFacadeGraphNodes` / `AskAnalyticsResponseBuilder` 终段（事件、`warehouse` 建仓命令） |
| `backend/wisedata-core` | `AskWorkflowGraphState`、`AskCompileGraphSteps`、规划/执行委托 |
| `backend/wisedata-server` | `AnalyticsDispatchPlannerImpl`（Graph 开启时跳过 Harness 内重复 `plan()`，先问数再建仓）；`ConversationController` SSE `graph_node` |
| 配置 | `application.yml` → `wisedata.analytics.ask-workflow-graph-*` |

### 节点拓扑（成功路径）

`resume_gate` → `boundary` →（v2）`intent` → `evidence` → `plan` → `join` → `legacy` → `feasibility` → `execute` →（失败可重规划）`reflect` → `plan` → … → `catalog` → `map_slots` → `events` → `report` → `narrative` → `warehouse` → `finalize` → END  

（非 v2：`legacy_plan` → `execute`；澄清 / 校验结束走 `map_terminal` → END。）

`warehouse` 节点在问数成功后按会话槽 `askAutoCreateWarehouse` 与 `PostAskWarehousePlanSupport` 生成 `etl.materialize_draft` 命令（写入 `AgentResponse.commands` 与 `warehouse_etl_command` 事件；Agent 链侧已 **去重** 只执行一次 materialize）。

### Checkpoint 与线程

| 机制 | 说明 |
|------|------|
| `interruptBefore(map_terminal)` | 澄清路径在 `map_terminal` 前中断，槽位 `askGraphCheckpoint` 保存续答上下文 |
| `AskGraphCheckpointService.resolveGraphThreadId` | 新问按 `workflowRunId` 隔离 MemorySaver；澄清续答复用 `graphThreadId` |
| Saver 模式 | `ask-graph-checkpoint-saver`：`off` / `slot_only` / `memory` / `redis`（见 [agent-roadmap.md](agent-roadmap.md)） |

### 配置项（`wisedata.analytics`）

| 配置项 | 默认 | 说明 |
|--------|------|------|
| `ask-workflow-graph-enabled` | `true` | 主路径走 Graph；`false` 时回退 Facade `ask()` |
| `ask-workflow-graph-shadow` | `false` | `true` 时 Graph 返回后后台再跑 legacy `ask()` 打对比日志 |
| `ask-workflow-graph-stream` | `true` | `GET .../stream` 推送 SSE `graph_node`（`ConversationController`） |
| `ask-graph-checkpoint-saver` | `memory` | 澄清续答；`slot_only` 无 Saver；`redis` 需 Redisson |
| `ask-execute-retry-max` | `2` | SQL 执行失败可回 `plan` 次数 |
| `ask-plan-reflection-enabled` | `true` | 重规划前写入反思要点（`reflect` 节点 + plan 校验重试） |
| `ask-plan-reflection-llm` | `false` | 反思是否额外调用短 LLM |
| `ask-explore-react-enabled` | `false` | 探索 bounded ReAct（slot `askExploreReactMode`） |

### 自主性分级

产品向 **副作用阶梯**（与 RBAC/OBO 正交）：槽位 `agentAutonomyLevel`；未写级别时「自动入仓」开 → 视为 **L2**。

| 级别 | 问数 | 建仓草案 `materialize` | 链上 `etl.run_full`（项目 auto-approve 时） |
|------|------|------------------------|---------------------------------------------|
| **L0** `L0_SUGGEST` | 可问数、偏澄清/建议 | 否 | 否 |
| **L1** `L1_READ_ONLY_ASK`（默认） | 只读问数 | 否 | 否 |
| **L2** `L2_AUTO_ETL_DRAFT` | 可问数 | 是（`askAutoCreateWarehouse` 或显式 L2） | 否 |
| **L3** `L3_AUTO_ETL_RUN` | 可问数 | 是 | 是（仍受治理、triple-factor、项目 ETL 审批配置） |

解析：`HarnessAutonomyPolicy.resolveFromSlots`；门面：`AskWarehousePreferences.autoCreateWarehouse` / `autoRunEtlJob`。  
API：`POST .../messages` body 可传 `agentAutonomyLevel`（`L0`…`L3` 或枚举名）或 `autoCreateWarehouse`（映射 L2/L1）。

策略类：`HarnessAutonomyPolicy`（`wisedata-harness`）；枚举能力：`AgentAutonomyLevel#allowsEtlMaterialize` / `allowsEtlJobRun`。

问数相关事件（工作台）：`graph_node`（含 `correlationId`）、`ask_workflow_error`、`result_suspicious`、`warehouse_etl_failed` / `etl_draft_created`、`loop_exhausted`、`loop_stuck`。

### 循环终止与防护

| 层次 | 正常终止 | 超限 / 无进展 |
|------|----------|----------------|
| **Harness Loop**（`HarnessAgentLoopRunner`） | `LoopMode.DONE`、无 handoff | `loop-max-depth`（默认 8）→ `loop_exhausted` |
| | `WAIT_USER` / `WAIT_EVENT` / `WAIT_JOB` 跳出同步 while | 等用户/摄取/审批事件后续跑 |
| | | 连续相同步指纹（`HarnessAgentLoopSignature`）→ `loop-max-same-step-streak`（默认 1，即连续 2 步相同）→ `loop_stuck` |
| **Agent 链** | 单轮内执行完命令 | Graph 路径 `commands` 与 `warehouse_etl_command` **去重**，避免 materialize 双跑 |
| **问数 StateGraph** | `finalize` → END；澄清 `interruptBefore(map_terminal)` | Plan↔Validate ≤3 次（带规则/可选 LLM **反思要点**）；execute 失败 → **`reflect`** → `plan`；`ask-execute-retry-max` |
| **ReAct**（ETL 清洗、探索） | 单次 `call` 结束 | `WiseDataReactAgentLimits`：`ModelCallLimitHook` + `ToolCallLimitHook` + `toolCallLimits(2, N)` + `CompileConfig.recursionLimit`；配置见 `clean-agent-max-steps`、`ask-explore-react-max-steps` |

`loop-enabled: false` 时只做 `HarnessAgentChainService.maybeChainAfter` 一轮，不做 handoff 多跳。

### 并发

| 层次 | 机制 |
|------|------|
| 会话 | `AgentRunGate` 先按 `sessionKey` 串行加锁，再申请运行配额；等待中的同会话请求不占用全局名额 |
| 准入 | 全局与单项目同时运行上限；超出则短暂等待后拒绝 |
| 模型 | 问数 LLM 走 `askLlmExecutor` 有界池 |
| SSE | `conversationSseExecutor` 有界池，并回放项目/用户上下文 |
| 槽位 | `mergeSlots` 按会话加锁，读改写不再互相覆盖 |

配置：`wisedata.harness.concurrency.*`、`wisedata.analytics.ask-llm-pool-size`。

Golden DSL 评测仍调用 `AnalyticsExecutionService.plan`（与 Graph `plan` 节点同源）。

### 问数前规划器 + 自动入仓（`wisedata.ask`）

- `planner-enabled-for-analytics`（默认 `true`）
- `auto-warehouse-pipeline-after-ask`（默认 `true`）：问数成功后再走 ETL 构图（经 Harness Agent 链，非 `server-warehouse-pipeline` 直跑）
- `auto-resume-after-etl`（默认 `true`）：流程 `FULL` 成功且 `etl_flow.source_session_key` 匹配时，由 `PlannerResumeService` 续跑原问数，事件 `analytics_resumed`
- 会话槽 `askAutoCreateWarehouse`：前端「自动入仓」；关闭则跳过 Agent 链 ETL 与 `PostAskWarehousePlanSupport` 下发的建仓命令

## 问数分析 Toolkit（SQL / 画像 / 透视）

| Tool / API | 说明 |
|------------|------|
| `analytics.semanticSql` | Unity 语义翻译 + 只读执行（Harness ToolGateway） |
| `analytics.describeDataset` | 样本列画像（空值、distinct、min/max） |
| `analytics.pivotDataset` | 样本透视汇总 |
| `POST /api/analytics/semantic-sql` | 同上（REST 调试） |
| `GET /api/analytics/datasets/{id}/describe` | 画像 |
| `GET /api/analytics/datasets/{id}/pivot` | 透视 |

SOP：`sop.analytics.sql-toolkit`、`sop.analytics.profile`、`sop.analytics.pivot`（`schema-harness-capabilities.sql`）。

## Tool 调用

- `PolicyEngine`：Agent×Tool 权限
- `SqlSafetyChecker`：DDL/DML/多语句拦截
- `ObOService`：ToolContext.principalId 强绑定
- `TraceService`：工具耗时轨迹

## API

| 路径 | 用途 |
|------|------|
| `GET /api/harness/knowledge/sops` | SOP 列表 |
| `POST /api/harness/knowledge/sops` | 维护 SOP |
| `GET /api/harness/skills` | Skill 目录 |
| `GET /api/harness/memory?principalId=` | 长期记忆 |
| `GET /api/harness/eval/summary` | 评测汇总（含 API/估计 Token、Golden 指标） |
| `POST /api/harness/eval/golden/run` | 跑批语义 Golden Set |
| `GET /api/harness/security/supply-chain` | 运行时 BOM 快照（CI 应用 OWASP Dependency-Check） |

## 数据库

基线已合并为 `schema-wise_data-base.sql`（由 `mysql-wise_data-bootstrap.sql` 加载）。Harness 相关段落在该文件内 **schema-harness-capabilities** 小节；历史说明：

- `schema-harness-capabilities.sql`
- `schema-harness-eval-v2.sql`（`harness_token_usage`、`harness_eval_golden*`）

## 配置（`wisedata.harness`）

```yaml
harness:
  security:
    input-guardrail-enabled: true
    output-guardrail-enabled: true
    sql-safety-enabled: true
    intent-validation-enabled: true
    obo-enforced: true
    rate-limit-per-minute: 120
    api-key-scopes:
      your-api-key:
        - read
        - write
        - admin
        - etl:run
        - semantic:publish
  eval:
    enabled: true
    record-token-estimate: true
```

## OWASP LLM Top 10（MVP 覆盖映射）

| 风险 | Harness 措施 |
|------|----------------|
| LLM01 注入 | InputGuardrailService |
| LLM02 不安全输出 | OutputGuardrailService |
| LLM06 敏感信息泄露 | 输出打码 + 现有 API 脱敏 |
| 过度代理 | PolicyEngine + OBO + 只读问数 |
| SQL 滥用 | SqlSafetyChecker + 行数限制（core） |

| LLM04 模型 DoS | `HarnessRateLimitFilter`（按 API Key / IP 分钟配额） |
| LLM05/授权 | `PolicyEngine` + `api-key-scopes` → `ApiKeyScopeHolder` → `constraints.apiKeyScopes` |
| 供应链 | `SupplyChainReporter` + CI Dependency-Check |

Token：`HarnessLlmService` 优先读 ChatResponse metadata 的 `usage`（`source=API`），否则用 `EvalRecorder.estimateTokens`（`source=ESTIMATE`）。