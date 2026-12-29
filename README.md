# 慧数 WiseData

**慧数**（**WiseData**）是 AI 原生的多 Agent 智能数据中台：用对话串联问数、建仓、ETL 与语义治理，数据按项目隔离，查询走语义层与只读 SQL。

> 命名见 [docs/BRANDING.md](docs/BRANDING.md)。Maven 模块 `wisedata-*`，Java 包 `com.wisedata`。

---

## 亮点

- **问数即交付**：工作台 `/workbench` 多轮对话、SSE、Workflow 事件卡。意图路由到六大 Specialist Agent（ETL / 问数 / 语义 / 目录 / 治理 / 多模态）。
- **可信问数管线**：`AskCompilePipeline` 走「意图 → Schema/术语/指标 RAG → DSL 规划 → 校验编译 → 只读执行」。LLM 产出结构化 `AnalyticsQuery`，SQL 由编译器生成。图表与 BI 报表、看板可落库复用。
- **问数驱动建仓**：分层未就绪时评估 `REUSE / CLARIFY / PARTIAL / FULL`，自动出 ETL 草案；`FULL` 成功后按会话续跑问数。
- **分层数仓 + AI 清洗**：ODS / DWD / DWS / DIM / ADS，物理表 `{projectCode}_{layer}_{code}`。支持数仓规划、AI 清洗到 DWD、ETL DAG 画布、审批后 FULL 运行，成功后自动登记数据集与血缘。
- **Unity 语义**：指标 / 维度 / 实体 / 物理绑定，ODS 导入后自动发现草稿，人工维护后走治理发布。另有派生数据集与指标归因。
- **数据飞轮**：采集问数与 ETL 事件 → 诊断 Insight → 手动或自动反哺 → Golden 回归验证。
- **治理与安全**：质量监控与 ETL 门禁、资产目录 / 数据地图 / 血缘、双向 Guardrails、OBO、三要素人工确认。多项目隔离 + IAM（角色 / 菜单 / 授权）。

---

## 架构

```
对话 / REST
    → wisedata-server
        → HarnessDispatchPipeline（护栏 · 上下文 · 路由 · 知识注入）
            → agents/* Facade
                → wisedata-core 域服务
```

| 目录 | 内容 |
|------|------|
| **backend/** | `wisedata-common` · `wisedata-core` · `wisedata-harness` · `agents/*` · `wisedata-server` |
| **frontend/** | React 控制台（开发端口 `5173`，代理 `/api` → `8080`） |
| **deploy/** | 运行说明、Compose 示例、医药 ODS 演示包 |
| **docs/** | 架构、库表、菜单 |

数据：MySQL `wise_data`（元数据）+ `wise_data_dw`（数仓）+ PostgreSQL `wise_data_vector`（pgvector）。当前项目由 `X-Project-Code` 决定。

---

## 技术栈

| 层级 | 技术 |
|------|------|
| 运行时 | JDK **21** |
| 后端 | Spring Boot **4.2.0**、Spring AI **2.1.0**、Spring AI Alibaba **2.1.0.1**、MyBatis-Plus **3.5.19**（Boot 4 starter）、springdoc **3.3.1** |
| 前端 | React **19**、Vite **8**、Ant Design **6**、TypeScript |
| 数据 | MySQL、PostgreSQL pgvector、JDBC 外部源 |

---

## 快速开始

1. 初始化数据库：见 **[docs/DATABASE.md](docs/DATABASE.md)**（在 `backend/wisedata-server/src/main/resources/db/` 下执行 bootstrap）。运行环境见 [deploy/README.md](deploy/README.md)。
2. 配置 `backend/wisedata-server/src/main/resources/application.yml`（前缀 `wisedata.*`）。常用环境变量：`WISEDATA_API_KEY`、`WISEDATA_JWT_SECRET`、`WISEDATA_ADMIN_PASSWORD`。
3. 仓库根目录：`mvn -pl backend/wisedata-server -am spring-boot:run`
4. `cd frontend && npm install && npm run dev`，打开 `http://localhost:5173` 登录。默认 `admin` / `admin@123`（可用 `WISEDATA_ADMIN_PASSWORD` 覆盖）。多项目时先选项目。

演示问数： [deploy/fixtures/pharma-demo-ods/](deploy/fixtures/pharma-demo-ods/README.md)。

**JDK 21**：IDE 报「模块未指定 JDK」见 [docs/ide-setup.md](docs/ide-setup.md)。

---

## 文档

| 文档 | 内容 |
|------|------|
| [docs/FEATURE-MENU.md](docs/FEATURE-MENU.md) | 功能菜单与路由 |
| [docs/architecture/harness.md](docs/architecture/harness.md) | Harness 管线、护栏、评测 |
| [docs/architecture/warehouse-ask-build.md](docs/architecture/warehouse-ask-build.md) | 问数驱动建仓 |
| [docs/architecture/data-flywheel-closed-loop.md](docs/architecture/data-flywheel-closed-loop.md) | 数据飞轮 |
| [docs/architecture/platform-four-pillars.md](docs/architecture/platform-four-pillars.md) | 语义 / 质量 / 目录 / Agent 安全 |
| [docs/REPO-LAYOUT.md](docs/REPO-LAYOUT.md) | 仓库目录与模块 |
