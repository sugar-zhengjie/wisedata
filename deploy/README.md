# 部署（Deploy）

与环境相关的资产：`docker-compose.example.yml`、演示数据 **`fixtures/`**。应用代码在 `backend/`、`frontend/`。

## 数据库（v1.0）

详见 **[docs/DATABASE.md](../docs/DATABASE.md)**。

| 步骤 | 在 `backend/wisedata-server/src/main/resources/db/` 执行 |
|------|--------------------------------------------------------|
| 业务库 | `mysql -u root -p < mysql-wise_data-bootstrap.sql` |
| 数仓 | `mysql -u root -p < mysql-wise_data_dw-bootstrap.sql` |
| 向量库 | `createdb wise_data_vector` 后 `psql … -f postgresql-bootstrap.sql` |

旧库只补结构：同一目录下 `schema-migrations-v1.0.sql`。

## 本地运行

| 组件 | 命令（仓库根） |
|------|----------------|
| 后端 | `mvn -pl backend/wisedata-server -am spring-boot:run`（**JDK 21**） |
| 前端 | `cd frontend && npm run dev` |

环境变量：`WISEDATA_API_KEY`、`WISEDATA_JWT_SECRET`、`WISEDATA_ADMIN_PASSWORD` 等见 `application.yml`。

## 演示数据

医药 ODS 复杂问数包：**[fixtures/pharma-demo-ods/README.md](./fixtures/pharma-demo-ods/README.md)**（含 `QUESTIONS.md` 验收清单）。

## Docker

`docker-compose.example.yml` 为示例，未内置镜像构建；生产镜像需自行 Dockerfile 多阶段打包。