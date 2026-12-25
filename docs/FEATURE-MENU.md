# 慧数 WiseData — 功能菜单一览

> 入口：登录后左侧导航（平台管理员可见「平台管理」分组）。当前项目由顶栏 **项目切换** 决定（`X-Project-Code`）。

## 首页与问数

| 菜单 | 路由 | 说明 |
|------|------|------|
| 首页 | `/` | 平台首页 |
| 问数 Workflow | `/workbench` | 多 Agent 问数 / 建仓对话 |

## 数仓开发

| 菜单 | 路由 | 说明 |
|------|------|------|
| 数据源 | `/datasources` | JDBC 等数据源 |
| 数据集 | `/datasets` | 分层 Tab、ODS 导入、DWD+ **字段设计** |
| 数仓规划 | `/warehouse/planning` | 数据域、分层覆盖矩阵 |
| 数据清洗 ETL | `/etl/flows` | 流程列表、画布 `/etl/flows/:id` |
| ETL 作业 | `/etl/jobs` | 运行记录 |

## 指标与语义

| 菜单 | 路由 | 说明 |
|------|------|------|
| 语义发现 | `/semantic/discover` | 表级发现 |
| 指标维护 | `/semantic/metrics` | 指标 CRUD/审批 |
| 维度维护 | `/semantic/dimensions` | 维度 |
| 实体维护 | `/semantic/entities` | 实体 |
| 物理绑定 | `/semantic/bindings` | 语义绑定 |
| Unity 语义 | `/unity/semantics` | 本体视图 |

## 知识库

| 菜单 | 路由 | 说明 |
|------|------|------|
| 数据标准 | `/standards` | 单位、字段标准、标准代码集 |
| 业务术语 | `/knowledge/terms` | 项目内术语与向量化 |
| 知识文档 | `/knowledge/docs` | 文档与 RAG |

## 数据资产

| 菜单 | 路由 | 说明 |
|------|------|------|
| 资产目录总览 | `/catalog/tccatalog` | 表/卷/模型/外部资产计数 + 血缘边列表与图 |
| 文件卷管理 | `/catalog/volumes` | 登记本地目录、扫描非结构化文件、提交摄取 |

## 治理与质量

| 菜单 | 路由 | 说明 |
|------|------|------|
| 数据地图 | `/catalog/map` | 按 ODS/DWD/DIM/DWS/ADS 查看当前项目数仓表、字段与上下游 |
| 数据血缘 | `/project/graphs` | 加工血缘与 ODS 语义关系 |
| 数据质量 | `/quality/rules` | 质量规则 |
| 治理审批 | `/governance/approvals` | Flow/指标等审批 |

## AI 与运维

| 菜单 | 路由 | 说明 |
|------|------|------|
| 模型配置 | `/models` | Chat / Embedding / Rerank |
| Agent 安全 | `/security/guardrails` | 护栏与确认 |
| 平台作业 | `/platform/jobs` | 异步作业（含术语向量化） |
| Harness 评测 | `/harness/eval` | 黄金评测 |

## 平台管理（仅平台管理员）

| 菜单 | 路由 | 说明 |
|------|------|------|
| 用户管理 | `/admin/users` | 账号、平台管理员标记 |
| 项目管理 | `/admin/projects` | 新建/启停项目；**ETL 自动审批**开关（开=提交后自动通过并 FULL） |
| 项目成员 | `/admin/project-members` | 用户 ↔ 项目角色 |

## 登录

| 路由 | 说明 |
|------|------|
| `/login` | 默认 `admin` / `admin123`（生产请改密码） |

## 介绍页（不进侧栏）

| 路由 | 说明 |
|------|------|
| `/capabilities` | 四大核心能力介绍，从首页进入 |