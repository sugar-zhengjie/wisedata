# 慧数 WiseData — 功能菜单一览

> 入口：登录后左侧导航（平台管理员可见「平台管理」分组）。当前项目由顶栏 **项目切换** 决定（`X-Project-Code`）。

## 智能工作台

| 菜单 | 路由 | 说明 |
|------|------|------|
| 概览 | `/` | 平台首页 |
| 慧数助手 | `/workbench` | 多 Agent 问数 / 问数建仓 |
| 平台作业 | `/platform/jobs` | 异步平台作业 |
| Harness 评测 | `/harness/eval` | 黄金评测 |
| 四大核心能力 | `/capabilities` | Unity / 质量 / Catalog / 安全 |

## 数据连接

| 菜单 | 路由 | 说明 |
|------|------|------|
| 数据源 | `/datasources` | JDBC 等数据源 |
| 数据集 | `/datasets` | 分层 Tab、ODS 导入、DWD+ **字段设计** |

## 编排与知识

| 菜单 | 路由 | 说明 |
|------|------|------|
| ETL 流程 | `/etl/flows` | 列表、审批、FULL（按权限） |
| ETL 流程编辑 | `/etl/flows/:id` | 表格编辑节点/边 |
| **ETL 画布** | `/etl/flows/:id/graph` | React Flow 可视化与保存 |
| ETL 作业 | `/etl/jobs` | 运行记录 |
| 业务术语 | `/knowledge/terms` | 项目内术语 |
| 知识文档 | `/knowledge/docs` | 文档与 RAG |
| 模型配置 | `/models` | 按**当前项目**配置 Chat/Embedding/Rerank |

## 项目图谱（M6）

| 菜单 | 路由 | 说明 |
|------|------|------|
| ODS·血缘图谱 | `/project/graphs` | ODS 语义关系 + 数据血缘（可交互图） |

## 资产与语义

| 菜单 | 路由 | 说明 |
|------|------|------|
| TC Catalog | `/catalog/tccatalog` | 多模态目录总览 |
| Volume Catalog | `/catalog/volumes` | 卷摄取 |
| Unity 语义 | `/unity/semantics` | 本体视图 |
| 数据质量 | `/quality/rules` | 质量规则 |
| Agent 安全 | `/security/guardrails` | 护栏与确认 |
| 语义发现 | `/semantic/discover` | 表级发现 |
| 指标维护 | `/semantic/metrics` | 指标 CRUD/审批 |
| 维度维护 | `/semantic/dimensions` | 维度 |
| 实体维护 | `/semantic/entities` | 实体 |
| 物理绑定 | `/semantic/bindings` | 语义绑定 |
| 治理审批 | `/governance/approvals` | Flow/指标等审批（`governance:decide`） |

## 平台管理（仅平台管理员）

| 菜单 | 路由 | 说明 |
|------|------|------|
| 用户管理 | `/admin/users` | 账号、平台管理员标记 |
| 项目管理 | `/admin/projects` | 新建/启停项目 |
| 项目成员 | `/admin/project-members` | 用户 ↔ 项目角色 |

## 登录

| 路由 | 说明 |
|------|------|
| `/login` | 默认 `admin` / `admin123`（生产请改密码） |

## 项目角色与典型权限

| 角色 | 权限摘要 |
|------|-----------|
| OWNER | 项目内全权（含审批、ETL FULL、字段设计） |
| DEVELOPER | ETL 编写/提交/FULL、语义/术语、字段设计 |
| APPROVER | 治理审批、提交审阅、预览 |
| ANALYST | 预览运行 |
| VIEWER | 只读（无写权限） |
| **平台 admin** | 全平台 + 任意项目 |

## 运维 SQL（按需）

1. `schema-platform-project.sql`  
2. `schema-platform-iam.sql`  
3. `schema-platform-m6-ext.sql`  
4. `schema-harness-eval-v2.sql`  
5. `schema-platform-ai-ready.sql`  

AI Ready 自检见 [docs/architecture/ai-ready-assessment.md](architecture/ai-ready-assessment.md)。