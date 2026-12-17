# WiseData MySQL 迁移顺序（wise_data）

在已有库上按序执行 `backend/wisedata-server/src/main/resources/db/` 下脚本（新环境可直接 `mysql-wise_data-bootstrap.sql`）。

| 顺序 | 脚本 | 说明 |
|------|------|------|
| 1 | `schema-migration-bi-report.sql` | BI 报表基础 |
| 2 | `schema-migration-analytics-suite.sql` | 问数分析套件 |
| 3 | `schema-migration-analytics-boundaries.sql` | 必加过滤、报表保存身份 |
| 4 | `schema-migration-metric-modeling.sql` | 指标分型、数仓规划、数据标准、事实维 |
| 5 | `schema-migration-dq-monitor.sql` | 质量监控（如使用） |

示例：

```bash
mysql -u root -p wise_data < schema-migration-metric-modeling.sql
```

本地 Windows：

```powershell
& 'C:\env\mysql-8.0.18-winx64\bin\mysql.exe' -uroot -proot -D wise_data -e "source c:/workspace-github/wisedata/backend/wisedata-server/src/main/resources/db/schema-migration-metric-modeling.sql"
```