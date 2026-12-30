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

可选 **Boot 4 运维**（默认关闭，开启后需 OTLP Collector 等）：

| 变量 | 说明 |
|------|------|
| `WISEDATA_VIRTUAL_THREADS` | `true` 时 Tomcat 等使用虚拟线程（I/O 密集可试） |
| `WISEDATA_TRACING_ENABLED` | 开启 Micrometer 追踪（仍可不推 OTLP） |
| `WISEDATA_OTLP_ENABLED` | `true` 时向 OTLP 推送 **指标 + Trace + 日志**（需先起 Collector，默认 `http://localhost:4318`） |
| `WISEDATA_OTLP_ENDPOINT` | Trace OTLP URL，默认 `…/v1/traces` |
| `WISEDATA_OTLP_METRICS_URL` | 指标 OTLP URL，默认 `…/v1/metrics` |
| `WISEDATA_TRACE_SAMPLE` | 采样率 0–1，默认 `0.1` |

未设 `WISEDATA_OTLP_ENABLED=true` 时不会连 OTLP（避免本机无 Collector 时刷 `Failed to export metrics`）。指标请用 **`/actuator/prometheus`** 抓取。

Actuator：`/actuator/health`、`/actuator/metrics`、`/actuator/prometheus`（与现有 API Key 过滤器一致，health 可匿名探测）。

## 演示数据

医药 ODS 复杂问数包：**[fixtures/pharma-demo-ods/README.md](./fixtures/pharma-demo-ods/README.md)**（含 `QUESTIONS.md` 验收清单）。

## Docker（本地数据库）

Windows 上已装 **Docker Desktop** 时，推荐：

```powershell
cd deploy
docker compose -f docker-compose.local.yml up -d
```

MySQL（`wise_data` + `wise_data_dw`）、PostgreSQL/pgvector（`5433`）、Redis（`6379`）安装、初始化 SQL、DBeaver 连接与排错见 **[docs/DOCKER-DATABASES.md](../docs/DOCKER-DATABASES.md)**。

`docker-compose.example.yml` 为旧版拓扑示例；本地开发请以 **`docker-compose.local.yml`** 为准。生产应用镜像需自行 Dockerfile 多阶段打包。