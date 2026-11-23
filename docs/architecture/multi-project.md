# 多项目隔离

- 表 `platform_project`；默认项目 `code=default`，`id=1`
- HTTP Header：`X-Project-Code` 或 `X-Project-Id`
- 业务数据按 `project_id` 过滤；前端 `localStorage` 键 `wisedata-project-code`