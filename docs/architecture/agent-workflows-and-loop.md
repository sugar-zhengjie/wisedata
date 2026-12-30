# Agent Workflow 模板与 Loop

## Agent 职责速查

| Agent | 用途 | 典型调度顺序 |
|-------|------|----------------|
| CATALOG | Volume / 摄取作业 | 摄取闭环第 1 步 |
| MULTIMODAL | 非结构化说明 | 可选，handoff CATALOG |
| ANALYTICS | 问数 DSL + 图表 | 直连 / 建仓后 / 摄取后 |
| ETL | 建仓 DAG、审批、FULL | Analytics 命令链后 |
| SEMANTIC | 指标口径 | 治理闭环第 1 步 |
| GOVERNANCE | 校验与发布审批 | Semantic 命令后 |
| ORCHESTRATOR | 寒暄兜底 | 弱意图 |

## 三条主 Workflow

1. **问数 + 建仓**：`ANALYTICS` → `warehouse_etl_command` → Harness chain `ETL` →（事件）→ 续跑 `ANALYTICS`
2. **摄取后问数**：`CATALOG`（`job_started`）→ `LoopMode.WAIT_JOB` / `ingest.completed` → `ANALYTICS`
3. **指标发布**：`SEMANTIC`（`governance.submit_metric_publish`）→ `GOVERNANCE` → `WAIT_USER` 审批 → 可选刷新 `SEMANTIC`

## Loop 配置

```yaml
wisedata:
  harness:
    agent-chain-enabled: true
    loop-enabled: true
    loop-max-depth: 8
    loop-max-same-step-streak: 1   # 连续 2 次相同步指纹则 loop_stuck
```

会话 slot：`loopCorrelationId`、`loopPhase`、`loopWaitEventType`、`loopPendingQuestion`、`loopResumeAgent`。

## 防死循环（Harness + ReAct + Graph）

| 层级 | 机制 | 配置 / 事件 |
|------|------|-------------|
| Harness 多跳 | `loopMaxDepth`，`WAIT_*` 挂起 | `loop-max-depth`；`loop_exhausted` |
| Harness 无进展 | 连续相同步指纹 | `loop-max-same-step-streak`；`loop_stuck` |
| Agent 链 | materialize 命令去重 | `HarnessAgentChainService` |
| 问数 Graph | 有限拓扑、`END` / `map_terminal` 澄清中断 | `ask-execute-retry-max`、plan 校验 ≤3 轮 |
| ETL / 探索 ReAct | 模型轮次 + 工具总次数 + 单工具最多 2 次 | `wisedata.etl.clean-agent-max-steps`；`ask-explore-react-max-steps`；`WiseDataReactAgentLimits` |

详见 [harness.md](harness.md) 中「循环终止与防护」小节。

## 验收（pharma ODS）

| 场景 | 预期 |
|------|------|
| ODS 探索、`requiresWarehouse=false` | 无 ETL 命令 |
| 自动建仓 + `requiresWarehouse` | `warehouse_etl_command` + ETL 草案 |
| 「摄取然后问数」mixed | `loop_waiting` + 摄取完成后自动问数 |
| 「发布指标 metricId=1」 | Semantic 发出治理 command |

独立 invoke 见 [agent-standalone-invoke.md](agent-standalone-invoke.md)。