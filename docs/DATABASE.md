# WiseData 数据库（v1.0 封板）

业务库 **MySQL `wise_data`**、数仓 **`wise_data_dw`**、向量库 **PostgreSQL `wise_data_vector`**。

**Docker Desktop 本地安装 MySQL / PostgreSQL / Redis**：见 **[DOCKER-DATABASES.md](./DOCKER-DATABASES.md)**。

脚本目录：

`backend/wisedata-server/src/main/resources/db/`

## 新环境（推荐）

在 `db/` 目录下执行（需 `mysql` 在 PATH，且当前工作目录为该目录）：

```bash
mysql -u root -p < mysql-wise_data-bootstrap.sql
mysql -u root -p < mysql-wise_data_dw-bootstrap.sql
createdb -U postgres wise_data_vector
psql -U postgres -d wise_data_vector -f postgresql-bootstrap.sql
```

Windows PowerShell 示例：

```powershell
Set-Location c:\workspace-github\wisedata\backend\wisedata-server\src\main\resources\db
& 'C:\env\mysql-8.0.18-winx64\bin\mysql.exe' -uroot -proot < mysql-wise_data-bootstrap.sql
```

`mysql-wise_data-bootstrap.sql` 会 `SOURCE` **`schema-wise_data-base.sql`**（基线 DDL 合集），再执行 **`schema-migrations-v1.0.sql`**（增量）。

## 已有库升级（仅补增量）

若库已按旧版分段脚本建过，只需补未执行过的变更时：

```bash
mysql -u root -p wise_data < schema-migrations-v1.0.sql
```

说明：

- 多数 `ALTER` / `CREATE IF NOT EXISTS` 可重复执行；若报 **列已存在**，可忽略该段或跳过整文件。
- **项目隔离**段使用 `information_schema` + `PREPARE`（仅适合 **mysql 客户端**），不要用 DBeaver 整文件执行该段。

## 使用 DBeaver / DataGrip

| 场景 | 文件 |
|------|------|
| 项目 `project_id` 按需手工 ALTER | `manual/dbeaver-project-scope.sql` |
| 仅补 `gov_approval.payload_json` | `manual/dbeaver-analytics-flywheel.sql` |
| `bi_report` 缺溯源列 | DBeaver：`manual/dbeaver-bi-report-provenance.sql`；mysql：`manual/bi-report-provenance-mysql-cli.sql`（可重复执行） |
| 飞轮新表与 `analytics_ask_event` 等 | 从 `schema-migrations-v1.0.sql` 中复制 **analytics-flywheel** 小节，分段执行 `CREATE` |

命令行一键补项目隔离（Windows）：

```powershell
.\run-project-scope-migration.ps1
```

（内部 `SOURCE schema-migrations-v1.0.sql` 全量增量；若已跑过可不必再跑。）

## v1.0 增量内容一览

`schema-migrations-v1.0.sql` 按顺序合并了原分段迁移，主要包括：

| 模块 | 内容摘要 |
|------|----------|
| ETL | Flow 会话/聊天、预览缓存、节点日志与 config、`last_planning_message` |
| BI | 报表（含 `provenance_json` / `compare_sql_text`）、看板项 `chart_type`、问数 workflow_run 关联 |
| 问数 / 分析 | 分析套件、边界与 RLS、可信问数术语、Harness Golden |
| 飞轮 | `analytics_ask_event`、`flywheel_insight`、Golden 回归、`gov_approval.payload_json`、Insight 动作与审计 |
| 治理 / 平台 | 指标建模与数仓规划、DQ 监控、IAM RBAC、**多项目 project_id**、`etl_auto_approve` |
| 助手 | `conversation_session.title` |
| 语义 OSI | `sem_derived_dataset`、`sem_metric_dependency`、`sem_model_run`、`sem_metric` 表达式扩展 |

业务库增量**仅**维护 **`schema-migrations-v1.0.sql`**（不再保留独立的 `schema-migration-*.sql` 分段文件）。

基础表结构在 **`schema-wise_data-base.sql`**；勿与增量重复手工建表。可选开发脚本见 `db/manual/`（如 `seed-copy-terms-project-1-to-2.sql`）。

## 与应用的关系

- 应用 **不会** 自动执行上述 SQL；部署前由 DBA / 运维按本说明执行。
- JDK 21、配置项见 `deploy/README.md` 与 `application.yml`。

## 历史说明

v1.0 封板前曾存在多个 `schema-migration-*.sql` 分段文件，已合并为 **`schema-migrations-v1.0.sql`** 以利维护。旧文档 `DATABASE-MIGRATIONS.md` 已废止，以此文件为准。