# BI Agent-Core 冒烟（pharma demo）

在执行 `schema-migrations-v1.0.sql`（含 `bi_report.provenance_json` 等 analytics-suite 小节）后：

1. 工作台问数：选 pharma 项目，问 [`deploy/fixtures/pharma-demo-ods/QUESTIONS.md`](../deploy/fixtures/pharma-demo-ods/QUESTIONS.md) 中一题（建议含「人数」或已发布指标）。
2. 确认回复含 `ask_trust` / 图表；打开 BI **报表**，点 **溯源**，可见 SQL 与指标/数据集标签。
3. 工作流 **生成看板** 成功后打开 BI **看板**；卡片有 **溯源** 与数据来源 Tag。
4. 在看板输入「把第 2 块改成饼图」点 **AI 改图**，图形类型应变化且数据仍可刷新。
5. 全局时间筛选 + **查询** 后，各卡 provenance/SQL 随重跑更新。