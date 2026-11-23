# 慧数 WiseData — M6 用户与项目权限（IAM）

**版本**：1.0（进行中）  
**前置**：M5 多项目（`platform_project`、`X-Project-Code`）  
**MVP 决策**：内置 **admin** 账号 + 密码（可配置），**平台管理员** 可管理全部项目并进入任意项目。

---

## 1. 目标与验收（M6-1）

| # | 验收项 |
|---|--------|
| 1 | `POST /api/auth/login` 用户名密码换取 JWT |
| 2 | 请求带 `Authorization: Bearer` 可替代（或与）`X-API-Key` 访问 API |
| 3 | 默认 `admin` 首次启动自动创建（密码见 `wisedata.security.default-admin-password`） |
| 4 | 平台管理员：用户 CRUD、项目 CRUD、**任意** `X-Project-Code` 有效 |
| 5 | 前端：登录页、Token 持久化、管理菜单（用户 / 项目） |
| 6 | SQL：`schema-platform-iam.sql` 可重复执行 |

后续 PR（M6-2+）：项目成员角色、`governance:decide` 权限、图谱与 ETL 画布见本文 §6。

---

## 2. 数据模型

### 2.1 `platform_user`

| 字段 | 说明 |
|------|------|
| id | PK |
| username | 唯一登录名 |
| password_hash | BCrypt |
| display_name | 显示名 |
| platform_admin | 1=可管全平台 |
| enabled | |
| created_at / updated_at | |

### 2.2 `platform_project_member`（M6-1 建表，M6-2 启用校验）

| 字段 | 说明 |
|------|------|
| project_id, user_id | UK |
| role_code | OWNER / DEVELOPER / APPROVER / ANALYST / VIEWER |
| enabled | |

**规则**：`platform_admin=1` **不查**成员表即可访问任意项目。

---

## 3. 请求上下文

```text
Filter 顺序（近似）:
  JwtAuthFilter        → UserContextHolder（userId, username, platformAdmin）
  ApiKeyAuthFilter     → JWT 已登录则放行；否则校验 X-API-Key；/api/auth/* 放行
  ProjectContextFilter → ProjectContextHolder（已有）
```

`UserContextHolder` 与 `ProjectContextHolder` 同在 `wisedata-common`，请求结束 `clear()`。

---

## 4. JWT

- HS256，`wisedata.security.jwt-secret`（≥32 字符）
- Claims：`sub`=userId，`username`，`platformAdmin`
- 默认有效期：`wisedata.security.jwt-expire-hours`（默认 24）

---

## 5. API（M6-1）

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/api/auth/login` | body: username, password → token + user |
| GET | `/api/auth/me` | 当前用户 |
| GET/POST | `/api/admin/users` | 平台管理员 |
| GET/POST/PUT | `/api/admin/projects` | 平台管理员（扩展项目 CRUD） |

业务 API 暂不做细粒度 RBAC；**M6-2** 在 `GovernanceService.decide`、`FlowService.submit/run` 接入。

---

## 6. 后续阶段（摘录）

| PR | 内容 |
|----|------|
| M6-2 | 成员邀请、角色→权限点、审批/FULL 门控 |
| M6-3 | 术语/审批/血缘 `project_id` 扫尾 |
| M6-4 | ODS 语义图 + 血缘图 UI |
| M6-5 | DWD+ 字段设计 / DDL |
| M6-6 | ETL React Flow 画布 |

架构说明：[project-rbac.md](../architecture/project-rbac.md)

---

## 7. 实施进度

| PR | 状态 | 说明 |
|----|------|------|
| M6-1 | 已落地 | admin 登录、JWT、管理页、IAM SQL |
| M6-2 | 已落地 | 成员/角色、权限点、ETL/治理门控、`/auth/capabilities` |
| M6-3 | 已落地 | 术语/审批/血缘 `project_id`、`schema-platform-m6-ext.sql` |
| M6-4 | 已落地 | `ProjectGraphService`、ODS 语义图 + 血缘图页 |
| M6-5 | 已落地 | `PUT /datasets/{id}/columns`、DWD+ 字段设计弹窗 |
| M6-6 | 已落地 | `EtlFlowGraphPage`（React Flow）、列表/编辑入口 |

---

## 8. 运维

1. 执行 `schema-platform-iam.sql`（在 `schema-platform-project.sql` 之后）  
2. 配置 `default-admin-password`（生产务必修改）  
3. 前端登录后 Header：`Authorization` + `X-Project-Code`

默认凭证（仅开发）：用户名 `admin`，密码 `admin123`（与 `application.yml` 一致）。