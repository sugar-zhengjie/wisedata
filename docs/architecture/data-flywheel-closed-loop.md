# 数据飞轮闭环（Collect → Analyze → Act → Verify）

本文说明 WiseData 问数与 Harness 编排上的飞轮：**采集事件 → 诊断 Insight → 全自动/手动反哺 → Golden 验证**。与 [Agent 工作流与 Loop](agent-workflows-and-loop.md) 共用 Harness `dispatch` 与 `AgentCommand` 链。

## Collect（传感）

| `eventType` | 来源 |
|-------------|------|
| `ASK` / `PLAN_ONLY` / `READINESS` / `RESUME` | 问数与 Planner |
| `PLAN_STAGE` | Ask v2 `AskCompilePipeline`、legacy `AnalyticsExecutionService` |
| `ASK` / `PLAN_ONLY`（Graph） | `AskWorkflowGraph` plan/execute 节点仍经 `AnalyticsExecutionService` + `FlywheelEventRecorder`（与 legacy 同调用点） |
| `AGENT_CHAIN` | `HarnessAgentChainService` |
| `ETL_LIFECYCLE` | `EtlCommandHandler` |
| `INGEST_LIFECYCLE` | `CatalogCommandHandler`、摄取完成 |
| `LOOP` | `HarnessAgentLoopRunner` |
| `SEMANTIC_DRAFT` | 问数成功自动登记语义草稿 |

存储表：`analytics_ask_event`。

## Analyze（诊断）

`FlywheelInsightService.refresh()` 扫描窗口内事件，写入 `flywheel_insight`，并填充 `suggested_action_json` + `action_status=PENDING`。

类型：`TERM_GAP`、`DQ_BLOCK`、`NEED_ETL`、`GOLDEN_FAIL`、`VERIFIED_PROMOTE`。

汇总 API：`GET /api/analytics/flywheel/summary` 含 `planStageCounts`。

## Act（反哺）

- **手动**：`POST /api/analytics/flywheel/insights/{id}/apply`
- **全自动**：`FlywheelAutoApplyCoordinator` 定时扫描 OPEN Insight，经 `FlywheelActionApplyService` 下发 Orchestrator / 术语草稿 / Golden 重跑

审计：`flywheel_action_log`。

### 配置（`wisedata.flywheel`）

```yaml
wisedata:
  flywheel:
    auto-apply-enabled: false
    auto-apply-project-ids: "1"   # 全局关闭时按项目 ID 白名单
    max-actions-per-run: 10
    allowed-insight-types: TERM_GAP,NEED_ETL,GOLDEN_FAIL,VERIFIED_PROMOTE
    auto-promote-verified: true
    verified-promote-hit-threshold: 5
    golden-after-etl: true
  analytics:
    auto-maintain-semantic-from-ask: true
```

`NEED_ETL` 自动动作要求会话 slot：`askAutoCreateWarehouse` + `plannerPendingQuestion`。

## Verify（验证）

- 审批后 / 飞轮触发：`FlywheelGoldenRegressionWorker` + `AnalyticsDslGoldenRunner`
- ETL FULL 成功：`FlywheelEtlGoldenListener`（可关 `golden-after-etl`）
- 每日：`FlywheelNightlyGoldenScheduler`
- Pharma 金标：`POST /api/analytics/flywheel/golden/import-pharma` 从 `deploy/fixtures/pharma-demo-ods/QUESTIONS.md` 导入

ETL FULL 完成会对产出数据集发布 `DatasetSchemaReindexEvent`（`FlywheelEtlSchemaReindexListener`）。

## 产品面

前端：**数据飞轮** 页展示指标、Plan 阶段分布、建议动作状态、执行日志。

DB 迁移：见 `schema-migrations-v1.0.sql`（含飞轮 Insight 动作列 + `flywheel_action_log`）。