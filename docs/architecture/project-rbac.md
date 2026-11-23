# 项目与用户权限（RBAC）

## 当前（M6-1）

- **认证**：JWT（`Authorization: Bearer`）或既有 **X-API-Key**
- **平台管理员**：`platform_user.platform_admin=1`，可管理用户/项目，**任意** `X-Project-Code` 均可解析
- **普通用户**（M6-2）：须存在于 `platform_project_member` 且 `enabled=1` 方可访问该项目

## 上下文

| Holder | 内容 |
|--------|------|
| `UserContextHolder` | userId, username, platformAdmin |
| `ProjectContextHolder` | projectId, projectCode |

## 默认管理员

启动时若不存在用户，创建 `admin`（密码 `wisedata.security.default-admin-password`）。