# 部署（Deploy）

本目录存放 **与环境相关** 的资产；业务代码在 `backend/`、`frontend/`。

## 数据库迁移

目录：`backend/wisedata-server/src/main/resources/db/`

**推荐（本地一键，均在 `db/` 目录下执行）：**

| 引擎 | 总脚本 | 库名 |
|------|--------|------|
| MySQL 业务 | `mysql-wise_data-bootstrap.sql` | `wise_data` |
| MySQL 数仓 | `mysql-wise_data_dw-bootstrap.sql` | `wise_data_dw` |
| PostgreSQL 向量 | `postgresql-bootstrap.sql` | `wise_data_vector`（先 `createdb`） |

```bash
mysql -u root -p < mysql-wise_data-bootstrap.sql
mysql -u root -p < mysql-wise_data_dw-bootstrap.sql
createdb -U postgres wise_data_vector
psql -U postgres -d wise_data_vector -f postgresql-bootstrap.sql
```

**按需单独执行**（路径相对于仓库根）：

1. `backend/wisedata-server/src/main/resources/db/schema-platform-project.sql`
2. `schema-platform-iam.sql`
3. `schema-platform-m6-ext.sql`
4. `schema-harness-eval-v2.sql`
5. `schema-platform-ai-ready.sql`（依赖 harness_eval_golden 表）
6. `schema-platform-model-project.sql`
6. 其余 `schema-*.sql`、`vector-init.sql` 按需

## 本地一键（参考）

| 步骤 | 命令 |
|------|------|
| 后端 | 仓库根：`mvn -pl backend/wisedata-server -am spring-boot:run` |
| 前端 | `cd frontend && npm run dev` |

环境变量：`WISEDATA_API_KEY`、`WISEDATA_JWT_SECRET`、`WISEDATA_ADMIN_PASSWORD` 等见 `application.yml`。

## Docker

`docker-compose.example.yml` 为 **示例**，未内置镜像构建；可按需增加 `Dockerfile`（多阶段：backend JAR + frontend 静态资源）。