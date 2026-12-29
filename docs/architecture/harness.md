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

`resume_gate` → `boundary` →（v2）`intent` → `evidence` → `plan` → `join` → `legacy` → `feasibility` → `execute` → `catalog` → `map_slots` → `events` → `report` → `narrative` → `warehouse` → `finalize` → END  

（非 v2：`legacy_plan` → `execute`；澄清 / 校验结束走 `map_terminal` → END。）

`warehouse` 节点在问数成功后按会话槽 `askAutoCreateWarehouse` 与 `PostAskWarehousePlanSupport` 生成 `etl.materialize_draft` 命令（写入 `AgentResponse.commands` 与 `warehouse_etl_command` 事件；Agent 链侧已 **去重** 只执行一次 materialize）。

### Checkpoint 与线程

| 机制 | 说明 |
|------|------|
| `interruptBefore(map_terminal)` | 澄清路径在 `map_terminal` 前中断，槽位 `askGraphCheckpoint` 保存续答上下文 |
| `AskGraphCheckpointService.resolveGraphThreadId` | 新问按 `workflowRunId` 隔离 MemorySaver；澄清续答复用 `graphThreadId` |
| 性能 | `ask-workflow-graph-checkpoint=false`（默认）时不逐节点写 MemorySaver；仅多轮澄清续答建议开 `true` |

### 配置项（`wisedata.analytics`）

| 配置项 | 默认 | 说明 |
|--------|------|------|
| `ask-workflow-graph-enabled` | `true` | 主路径走 Graph；`false` 时回退 Facade `ask()` |
| `ask-workflow-graph-shadow` | `false` | `true` 时 Graph 返回后后台再跑 legacy `ask()` 打对比日志 |
| `ask-workflow-graph-stream` | `true` | `GET .../stream` 推送 SSE `graph_node`（`ConversationController`） |
| `ask-workflow-graph-checkpoint` | `false` | 澄清续答 + MemorySaver；开启会显著增加耗时 |

问数相关事件（工作台）：`graph_node`、`ask_workflow_error`（编排失败，中文文案）、`warehouse_etl_failed` / `etl_draft_created`（建仓链；同轮草案成功时前端不展示失败卡）。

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