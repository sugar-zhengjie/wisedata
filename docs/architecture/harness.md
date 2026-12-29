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
6. Agent Facade 执行（问数可选 **Alibaba StateGraph** 子图，见下）
7. **输出护栏**（凭据样式打码）
8. **记忆回写** + **Eval 记录** + **`harness_token_usage` 落库**

## 问数前规划器（Analytics → 就绪 → ETL → 再问数）

面向普通问数（`IntentRouter` → `ANALYTICS`），在调用 `AnalyticsAgentFacade` 之前由 server 模块的 `AnalyticsDispatchPlannerImpl` 评估分层就绪度（`WarehouseReuseService` / `AnalyticsReadinessService`）：

| 就绪结果 | 行为 |
|----------|------|
| **REUSE** | 写入会话槽 `activeDatasetId`，继续问数 Facade |
| **CLARIFY** | 返回澄清 + 事件 `data_not_ready_plan` / `clarification_required` |
| **PARTIAL / FULL** | 事件 `warehouse_plan` + `data_not_ready_plan`，置信度达标时自动生成 ETL 草案（`flow_draft_ready`） |

显式「建仓/分层」类问句仍走 `WarehouseAskBridge`，与规划器共用 `WarehousePlanOrchestrator`。

## 问数 StateGraph（`AskWorkflowGraph`，可选）

Harness **控制面不变**（上表 1–5、7–8）；开关打开时 `AskWorkflowGraphOrchestrator` 运行完整 StateGraph（`analytics-agent` 装配）：`boundary` → v2：`intent` → `evidence` → `plan` → `join` → `legacy` → `feasibility` → `execute` → `catalog` → `map_slots` → `events` → `report` → `narrative` → `warehouse` → `finalize`；非 v2：`legacy_plan` → `execute`；澄清/验证走 `map_terminal`。节点委托 `AskCompileGraphSteps` / `AnalyticsExecutionService` / `AskAnalyticsResponseBuilder` 分步方法，与 legacy `ask()` + Facade 等价。

| 配置项 | 默认 | 说明 |
|--------|------|------|
| `wisedata.analytics.ask-workflow-graph-enabled` | `true` | 主路径走 Graph |
| `wisedata.analytics.ask-workflow-graph-shadow` | `false` | Graph 返回 + 后台与 legacy `ask()` 对比日志 |
| `wisedata.analytics.ask-workflow-graph-stream` | `true` | `/sessions/{key}/stream` 推送 SSE `graph_node` |
| `wisedata.analytics.ask-workflow-graph-checkpoint` | `true` | 澄清前 `interruptBefore(map_terminal)` + 会话槽 `askGraphCheckpoint`；下轮在 `workflowAwaitingClarify` 时从 `resume_gate`→`evidence` 重跑（合并 `用户补充`），跳过 Intent |

Golden DSL 仍调用 `AnalyticsExecutionService.plan`（与 Graph plan 节点同源）。

配置：

- `wisedata.ask.planner-enabled-for-analytics`（默认 `true`）
- `wisedata.ask.auto-resume-after-etl`（默认 `true`）：流程 `FULL` 成功且 `etl_flow.source_session_key` 匹配时，由 `PlannerResumeService` 触发 `dispatchPlannerResume`，并发出 `analytics_resumed` 事件。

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