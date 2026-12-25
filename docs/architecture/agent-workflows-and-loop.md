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
```

会话 slot：`loopCorrelationId`、`loopPhase`、`loopWaitEventType`、`loopPendingQuestion`、`loopResumeAgent`。

## 验收（pharma ODS）

| 场景 | 预期 |
|------|------|
| ODS 探索、`requiresWarehouse=false` | 无 ETL 命令 |
| 自动建仓 + `requiresWarehouse` | `warehouse_etl_command` + ETL 草案 |
| 「摄取然后问数」mixed | `loop_waiting` + 摄取完成后自动问数 |
| 「发布指标 metricId=1」 | Semantic 发出治理 command |

独立 invoke 见 [agent-standalone-invoke.md](agent-standalone-invoke.md)。