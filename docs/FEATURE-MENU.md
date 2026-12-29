# 慧数 WiseData — 功能菜单一览

> 登录后进入控制台。多项目时先到 `/select-project`。当前项目由顶栏切换决定（`X-Project-Code`）。  
> 侧栏优先读 IAM 菜单（`GET /api/auth/menus`，按角色过滤）；接口失败时回退到前端内置菜单。平台管理员可见「平台管理」。

## 首页与问数

| 菜单 | 路由 | 说明 |
|------|------|------|
| 首页 | `/` | 平台概览，入口到问数工作台与四大能力 |
| 问数 Workflow | `/workbench` | 多 Agent 问数 / 建仓对话（SSE、Workflow 事件卡） |
| BI 报表 | `/bi/charts` | 问数落库报表；打开重跑、下钻、CSV/Excel 导出、cron 刷新 |
| BI 看板 | `/bi/dashboards` | 多图看板；详情 `/bi/dashboards/:dashboardId` |

## 数仓开发

| 菜单 | 路由 | 说明 |
|------|------|------|
| 数据源 | `/datasources` | JDBC 等数据源 |
| 数据集 | `/datasets` | 分层 Tab、ODS 导入、DWD+ 字段设计 |
| 数仓规划 | `/warehouse/planning` | 数据域、分层覆盖矩阵 |
| AI 清洗到 DWD | `/warehouse/ods-to-dwd` | 建 DWD 逻辑壳、语义发现，并可生成清洗 ETL 草案 |
| 数据清洗 ETL | `/etl/flows` | 流程列表；画布 `/etl/flows/:id`，表格编辑 `/etl/flows/:id/table` |
| ETL 作业 | `/etl/jobs` | 运行记录 |

## 指标与语义

| 菜单 | 路由 | 说明 |
|------|------|------|
| 语义发现 | `/semantic/discover` | 表级发现 |
| 指标维护 | `/semantic/metrics` | 原子 / 派生 / 复合指标，CRUD 与审批 |
| 派生数据集 | `/semantic/derived-datasets` | OSI 派生数据集草稿、校验与发布 |
| 指标归因 | `/semantic/attribution` | 按基期 / 当期做指标归因 |
| 维度维护 | `/semantic/dimensions` | 维度 |
| 实体维护 | `/semantic/entities` | 实体 |
| 物理绑定 | `/semantic/bindings` | 语义绑定 |
| Unity 语义 | `/unity/semantics` | 本体视图与 NL2SQL |

语义建模在侧栏为子菜单。`/semantic/derived-datasets`、`/semantic/attribution` 已有页面与路由；首次空库的 IAM 种子尚未写入这两项，可在「菜单管理」补上，或走前端兜底菜单。

## 知识库

| 菜单 | 路由 | 说明 |
|------|------|------|
| 数据标准 | `/standards` | 单位、字段标准、标准代码集 |
| 业务术语 | `/knowledge/terms` | 项目内术语与向量化 |
| 知识文档 | `/knowledge/docs` | 文档与 RAG |

## 数据资产

| 菜单 | 路由 | 说明 |
|------|------|------|
| 资产目录总览 | `/catalog/tccatalog` | 表 / 卷 / 模型 / 外部资产计数 + 血缘边列表与图 |
| 文件卷管理 | `/catalog/volumes` | 登记本地目录、扫描非结构化文件、提交摄取 |

## 治理与质量

| 菜单 | 路由 | 说明 |
|------|------|------|
| 数据地图 | `/catalog/map` | 按 ODS / DWD / DIM / DWS / ADS 查看当前项目数仓表、字段与上下游 |
| 数据血缘 | `/project/graphs` | 加工血缘与 ODS 语义关系 |
| 数据质量 | `/quality/rules` | 按数据集建监控任务、规则、告警订阅；支持自然语言生成规则 |
| 治理审批 | `/governance/approvals` | Flow / 指标等审批 |

## AI 与运维

| 菜单 | 路由 | 说明 |
|------|------|------|
| 模型配置 | `/models` | Chat / Embedding / Rerank |
| Agent 安全 | `/security/guardrails` | 护栏与确认 |
| 平台作业 | `/platform/jobs` | 异步作业（含术语向量化） |
| 数据飞轮 | `/analytics/flywheel` | 问数轨迹、Insight、建议动作与 Golden 回归 |
| Harness 评测 | `/harness/eval` | Golden 评测与 Token 汇总 |

`/analytics/flywheel` 已有页面与路由；首次空库的 IAM 种子尚未写入该项。

## 平台管理（仅平台管理员）

| 菜单 | 路由 | 说明 |
|------|------|------|
| 用户管理 | `/admin/users` | 账号、平台管理员标记 |
| 项目管理 | `/admin/projects` | 新建 / 启停项目；**ETL 自动审批**（开 = 提交后自动通过并 FULL） |
| 项目成员 | `/admin/project-members` | 用户 ↔ 项目主角色 |
| 角色管理 | `/admin/roles` | 角色、权限码、菜单授权 |
| 菜单管理 | `/admin/menus` | 侧栏菜单树 |
| 人员授权 | `/admin/assignments` | 追加平台级角色或同项目叠加角色 |

## 登录与选项目

| 路由 | 说明 |
|------|------|
| `/login` | 默认 `admin` / `admin@123`（可用 `WISEDATA_ADMIN_PASSWORD` 覆盖；生产请改密码） |
| `/select-project` | 可访问项目多于一个时选择当前项目 |

## 介绍页（不进侧栏）

| 路由 | 说明 |
|------|------|
| `/capabilities` | 四大核心能力介绍，从首页进入 |
| `/buddy` | 重定向到 `/workbench` |
