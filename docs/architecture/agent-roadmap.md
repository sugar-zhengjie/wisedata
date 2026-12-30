# Agent 能力路线图（P0–P2）

与 [Harness](harness.md) 配套：问数 StateGraph、自主性、有界重规划、探索 ReAct、ETL 多轮清洗、checkpoint 策略。

## 能力对照

| 能力 | 配置 / 代码 |
|------|-------------|
| Checkpoint `off` / `slot_only` / `memory` / `redis` | `wisedata.analytics.ask-graph-checkpoint-saver` |
| 澄清槽位 | `askGraphCheckpoint` |
| Execute 失败回 plan | `ask-execute-retry-max`（默认 2）→ 图节点 **`reflect`**（`AskPlanReflectionService`） |
| Plan 校验重试反思 | `ask-plan-reflection-enabled` / `ask-plan-reflection-llm` |
| 空结果提示 | 事件 `result_suspicious` |
| 全链路 correlation | slot `dispatchCorrelationId`，`GET /api/harness/sessions/{key}/trace` |
| 自主性 L0–L3 | `agentAutonomyLevel`；L2=草案 / L3=可链 `run_full`；`HarnessAutonomyPolicy` |
| 探索 ReAct | `ask-explore-react-enabled` + slot `askExploreReactMode` |
| ETL 清洗多轮 | `wisedata.etl.clean-agent-checkpoint-enabled`，threadId `session:etl:flow:node` |
| ReAct 步数上限 | `WiseDataReactAgentLimits`（`clean-agent-max-steps` / `ask-explore-react-max-steps`） |
| Harness 无进展停 loop | `loop-max-same-step-streak` → 事件 `loop_stuck` |

## Checkpoint 运维

- **slot_only**：无 Graph Saver；重启后靠槽位重跑 evidence/plan。
- **memory**：单实例 MemorySaver；多副本请用 **redis** 并配置 `spring.data.redis` / Redisson。
- **redis** 不可用： `ask-graph-checkpoint-redis-fallback: memory`。

## 验收清单

1. 澄清续答：`memory` / `slot_only` 各测一轮。
2. Execute 可重试错误：最多 `ask-execute-retry-max` 次回 plan。
3. 成功但 0 行 → `result_suspicious`。
4. 探索模式：只读 tool，不触发 ETL 链。
5. `GET .../trace` 含 `correlationId` 与 `workflowTrace`。