# wise_data 脚本目录（v1.0）

| 文件 | 用途 |
|------|------|
| **`mysql-wise_data-bootstrap.sql`** | 新库：基线 + 增量 |
| **`schema-wise_data-base.sql`** | 业务库基线 DDL（由 bootstrap SOURCE，勿单独对空库执行） |
| **`schema-migrations-v1.0.sql`** | **唯一**业务库增量（含 semantic-osi 等；勿再新增 `schema-migration-*.sql`） |
| **`mysql-wise_data_dw-bootstrap.sql`** | 数仓库（仅建库，表由应用创建） |
| **`postgresql-bootstrap.sql`** | pgvector 向量库 |
| **`manual/`** | DBeaver 辅助、可选数据脚本 |
| `run-project-scope-migration.ps1` | Windows：对已有库执行 v1.0 增量 |

完整说明：**[docs/DATABASE.md](../../../../../../docs/DATABASE.md)**。