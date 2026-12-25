# Agent 独立调用（Harness 底座）

领域 Agent（问数、ETL、目录等）通过 `AgentFacade` 暴露能力；Buddy 会话仅是一种编排入口。

## HTTP

```http
POST /api/harness/agents/{ANALYTICS|ETL|...}/invoke
Content-Type: application/json

{
  "sessionId": "可选，用于 slot 与 workflow",
  "message": "自然语言（可选）",
  "triggerBy": "api-user",
  "commands": [],
  "constraints": {}
}
```

请求头需带项目上下文（与 REST 一致，`X-Project-Id`）。调用走 `OrchestratorService` 全链路（guardrail、Agent Loop、命令链）。

ETL 结构化建仓（推荐）在请求体扩展 `commands` 字段（与 `AgentRequest.commands` 同构），或由问数响应中的 `warehouse_etl_command` 事件经 `HarnessAgentChainService` 自动链式调用。

Workflow 与 Loop 说明见 [agent-workflows-and-loop.md](agent-workflows-and-loop.md)。

## 配置

```yaml
wisedata:
  harness:
    agent-chain-enabled: true
    loop-enabled: true
    loop-max-depth: 8
  ask:
    server-warehouse-pipeline: false
```

- `server-warehouse-pipeline: false`：禁止 server 侧 `AskWarehouseEtlFollowUpService` 直接写 Flow；入仓走问数 → ETL 命令链。
- 工作流时间线（建仓/审批/运行）由 `HarnessWorkflowCoordinator` 更新，Agent 实现类不应依赖 `WorkflowTimelineService`。