# 部署（Deploy）

本目录存放 **与环境相关** 的资产；业务代码在 `backend/`、`frontend/`。

## 数据库迁移

按顺序执行（路径相对于仓库根）：

1. `backend/wisedata-server/src/main/resources/db/schema-platform-project.sql`
2. `schema-platform-iam.sql`
3. `schema-platform-m6-ext.sql`
4. `schema-platform-ai-ready.sql`
5. `schema-harness-eval-v2.sql`
6. 其余 `schema-*.sql`、`vector-init.sql` 按需

## 本地一键（参考）

| 步骤 | 命令 |
|------|------|
| 后端 | 仓库根：`mvn -pl backend/wisedata-server -am spring-boot:run` |
| 前端 | `cd frontend && npm run dev` |

环境变量：`WISEDATA_API_KEY`、`WISEDATA_JWT_SECRET`、`WISEDATA_ADMIN_PASSWORD` 等见 `application.yml`。

## Docker

`docker-compose.example.yml` 为 **示例**，未内置镜像构建；可按需增加 `Dockerfile`（多阶段：backend JAR + frontend 静态资源）。