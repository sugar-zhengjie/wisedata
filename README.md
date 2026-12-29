# 慧数 WiseData

<p align="center">
  <strong>AI 原生的对话式数据中台</strong><br/>
  问数 · 建仓 · ETL · 语义治理 · BI 一体，数据按项目隔离，分析走语义层与只读 SQL。
</p>

<p align="center">
  <a href="docs/FEATURE-MENU.md">功能菜单</a> ·
  <a href="docs/DATABASE.md">数据库</a> ·
  <a href="deploy/fixtures/pharma-demo-ods/README.md">医药演示包</a> ·
  <a href="docs/architecture/harness.md">Harness 架构</a> ·
  <a href="LICENSE">Apache-2.0</a>
</p>

> 产品中文名 **慧数**，英文名 **WiseData**。Maven 模块 `wisedata-*`，Java 包 `com.wisedata`。命名说明见 [docs/BRANDING.md](docs/BRANDING.md)。

---

## 这是什么

**慧数 AI 数据平台**面向「业务要问数、工程要建仓、治理要可追溯」三类角色，用**对话工作台**把整条链路串起来：

| 能力 | 说明 |
|------|------|
| **问数 Workflow** | 自然语言提问 → Schema/术语 RAG → LLM 规划 DSL → 校验编译 → 只读执行 → 图表/解读；分层未就绪时可自动出 ETL 草案并审批后续跑 |
| **BI 报表 / 看板** | 问数结果可沉淀为报表卡片，组合为看板，支持多种图表类型与 SQL 溯源 |
| **分层数仓** | ODS / DWD / DWS / DIM / ADS，数据集注册、预览、列元数据；支持导入与按项目物理表隔离 |
| **数据清洗 ETL** | 可视化 DAG 画布、AI 助手生成流程、全量/增量运行与作业追踪 |
| **Unity 语义** | 维度/指标/实体自动发现草稿、物理绑定、派生指标与治理发布 |
| **知识库** | 业务术语、知识文档、**表结构向量**（pgvector）支撑问数召回 |
| **治理与质量** | 数据质量监控任务与规则、资产目录、血缘、审批 |
| **AI 运维** | 项目级 CHAT / EMBEDDING / RERANK 配置、Harness Golden 评测与 Agent 运行可观测 |

技术路线对齐 **RAG + LLM 规划 → 结构化 DSL → 编译执行**（可参考 Spring AI Alibaba DataAgent 类管线），避免 Agent 直接吐不可审计的 SQL 字符串。

---

## 界面预览

<details>
<summary>点击展开截图（路径：<code>docs/screenshots/</code>）</summary>

### 问数工作台

对话中完成解读、ETL 草案、审批与语义 SQL 执行；右侧展示 Workflow 步骤。

![问数工作台](docs/screenshots/01-workbench-ask.png)

### BI 看板

将问数卡片组合为看板，支持表格、柱状图、饼图等，并展示数据质量提示。

![BI 看板](docs/screenshots/02-bi-dashboard.png)

### 数据集（ODS 等分层）

注册 ODS、维护列与预览，为数仓与问数提供 catalog。

![数据集](docs/screenshots/03-datasets-ods.png)

### ETL 清洗画布

拖拽节点编排清洗流程，支持 AI 助手与全量运行。

![ETL 画布](docs/screenshots/04-etl-canvas.png)

### 语义维度维护

问数/ETL 自动登记的维度草稿，可编辑、派生指标并提交治理。

![维度维护](docs/screenshots/05-semantic-dimensions.png)

### 业务术语

术语与同义词向量化，参与问数 RAG。

![业务术语](docs/screenshots/06-business-glossary.png)

### 知识文档与 Schema 向量

文档分块入库；表/列结构写入向量索引，支持语义检索。

![Schema 向量](docs/screenshots/07-knowledge-schema-vector.png)

### 数据质量

按表配置监控任务与规则，支持 AI 辅助新增规则。

![数据质量](docs/screenshots/08-data-quality.png)

### 模型配置

按项目隔离 CHAT / EMBEDDING / RERANK，OpenAI 兼容或 DashScope。

![模型配置](docs/screenshots/09-model-config.png)

### Harness 评测

Golden 用例、Agent 跑批成功率与 Token 统计。

![Harness 评测](docs/screenshots/10-harness-evaluation.png)

</details>

---

## 核心亮点

- **问数即交付**：`/workbench` 多轮对话、SSE、事件卡（图表 / 澄清 / 建仓确认 / `graph_node` / 建仓失败提示）。六大 Specialist Agent：ETL、问数、语义、目录、治理、多模态。
- **问数 StateGraph（默认开启）**：Spring AI Alibaba `StateGraph` 编排问数（`AskWorkflowGraphOrchestrator`），与 legacy `AnalyticsExecutionService.ask()` **二选一**（`ask-workflow-graph-enabled`）。节点经 `AskCompileGraphSteps` / `AskAnalyticsResponseBuilder` 与旧路径等价；详见 [docs/architecture/harness.md](docs/architecture/harness.md#问数-stategraphaskworkflowgraph)。
- **可信问数管线**：`AskCompilePipeline` — 意图 → 证据包（Schema 召回 Top-N + 分数）→ Plan / JOIN 规划 → `AskDslValidator` → 只读执行。失败时区分「大模型失败 / 字段缺失 / 低置信度表歧义」等澄清类型；Graph 异常以事件 `ask_workflow_error` 返回中文说明。
- **问数驱动建仓**：`AnalyticsReadinessService` 输出 REUSE / CLARIFY / PARTIAL / FULL；问数成功后由 **Harness Agent 链** 下发 `etl.materialize_draft`（需会话开启「自动入仓」），失败事件 `warehouse_etl_failed`；FULL 成功后按会话续跑问数。
- **分层数仓 + AI 清洗**：物理表 `{projectCode}_{layer}_{code}`；规划、画布 ETL、审批后运行并登记血缘。
- **数据飞轮**：问数/ETL 事件 → Insight 规则 → Golden 回归（Harness）。
- **治理与安全**：质量门禁、资产目录、Guardrails、项目 RBAC、三要素确认。

---

## 架构

```
浏览器 / REST
    → wisedata-server（ConversationController · AnalyticsDispatchPlannerImpl）
        → HarnessDispatchPipeline（护栏 · 上下文 · 路由 · 知识注入 · Agent 链）
            → agents/* Facade
                → analytics-agent：AskWorkflowGraphOrchestrator（StateGraph，可关）
                → wisedata-core 域服务（AskCompilePipeline · 数仓规划）
```

| 目录 | 内容 |
|------|------|
| **backend/** | `wisedata-common` · `wisedata-core` · `wisedata-harness` · `agents/*` · `wisedata-server` |
| **frontend/** | React 控制台（开发 `5173`，代理 `/api` → `8080`） |
| **deploy/** | Compose、医药 ODS 演示数据与问句样例 |
| **docs/** | 架构、库表、菜单、**screenshots** |

**存储**：MySQL `wise_data`（元数据）+ `wise_data_dw`（数仓）+ PostgreSQL `wise_data_vector`（pgvector）。当前项目由 `X-Project-Code` 解析。

---

## 技术栈

| 层级 | 技术 |
|------|------|
| 运行时 | JDK **21** |
| 后端 | Spring Boot **4.2.0**、Spring AI **2.1.0**、Spring AI Alibaba **2.1.0.1**、MyBatis-Plus、springdoc |
| 前端 | React **19**、Vite **8**、Ant Design **6**、TypeScript |
| 数据 | MySQL、PostgreSQL + pgvector、JDBC 外部源 |

---

## 快速开始

1. **初始化数据库**：见 [docs/DATABASE.md](docs/DATABASE.md)（`backend/wisedata-server/src/main/resources/db/` 下 bootstrap）。
2. **配置**：`backend/wisedata-server/src/main/resources/application.yml`（`wisedata.*`）。常用环境变量：`WISEDATA_API_KEY`、`WISEDATA_JWT_SECRET`、`WISEDATA_ADMIN_PASSWORD`。
3. **启动后端**（仓库根目录）：
   ```bash
   mvn -pl backend/wisedata-server -am spring-boot:run
   ```
4. **启动前端**：
   ```bash
   cd frontend && npm install && npm run dev
   ```
   打开 http://localhost:5173 ，默认 `admin` / `admin@123`（可用 `WISEDATA_ADMIN_PASSWORD` 覆盖）。多项目请先选择项目。
5. **模型**：在「AI 与运维 → 模型配置」为当前项目配置 CHAT、EMBEDDING；OpenAI 兼容网关的 `baseUrl` 建议以 `/v1` 结尾（如 `https://your-gateway.com/v1`）。
6. **演示问数**：[deploy/fixtures/pharma-demo-ods/](deploy/fixtures/pharma-demo-ods/README.md)。

运行与 Compose 说明：[deploy/README.md](deploy/README.md)。IDE 使用 JDK 21：[docs/ide-setup.md](docs/ide-setup.md)。

---

## 开源与参与

本项目以 **[Apache License 2.0](LICENSE)** 开源。你可自由使用、修改与分发，但需保留版权声明与许可全文；再分发时请注明修改项。许可**不**授予「慧数 / WiseData」等产品名称商标使用权。

欢迎 Issue / PR：缺陷修复、文档、问数管线与 DataAgent 对齐、新的行业演示包等。

部署前请在自有环境配置模型密钥与数据库，勿将生产密钥提交仓库。

---

## 文档索引

| 文档 | 内容 |
|------|------|
| [docs/FEATURE-MENU.md](docs/FEATURE-MENU.md) | 功能菜单与路由 |
| [docs/architecture/harness.md](docs/architecture/harness.md) | Harness、护栏、评测 |
| [docs/architecture/warehouse-ask-build.md](docs/architecture/warehouse-ask-build.md) | 问数驱动建仓 |
| [docs/architecture/data-flywheel-closed-loop.md](docs/architecture/data-flywheel-closed-loop.md) | 数据飞轮 |
| [docs/plans/2026-12-24-generic-ask-pipeline-dataagent-alignment.md](docs/plans/2026-12-24-generic-ask-pipeline-dataagent-alignment.md) | 问数管线与 DataAgent 对齐 |
| [docs/REPO-LAYOUT.md](docs/REPO-LAYOUT.md) | 仓库目录与模块 |

---

## 联系

产品反馈、合作与技术支持：

**2421275302@qq.com**