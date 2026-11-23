# 慧数 WiseData

**慧数**（**WiseData**）是 **AI 原生** 多 Agent **智能数据中台**：数据 + 智能 + 引擎一体，由对话工作台、Harness 编排、Unity 语义、ETL / 目录 / 质量 / 治理组成。

> 命名见 [docs/BRANDING.md](docs/BRANDING.md)。Maven 模块 `wisedata-*`、Java 包 `com.wisedata`。

---

## 技术栈

| 层级 | 技术 |
|------|------|
| **运行时** | JDK **21** |
| **后端** | Spring Boot **3.3.5**、Spring AI **1.1.2**、Spring AI Alibaba **1.1.2.3**、MyBatis-Plus **3.5.9** |
| **前端** | React **19**、Vite **5**、Ant Design **6**、TypeScript |
| **数据** | MySQL（元数据 + 数仓）、PostgreSQL pgvector、JDBC 外部源 |

---

## 架构与模块

对话请求经 **HarnessDispatchPipeline** → 六大 Specialist Agent（ETL / 问数 / 语义 / 目录 / 治理 / 多模态）→ 核心域服务。  
模块说明见 [docs/architecture/harness.md](docs/architecture/harness.md)、[docs/architecture/platform-four-pillars.md](docs/architecture/platform-four-pillars.md)。  
数仓/M5 路线图见 [docs/plans/warehouse-m5-project-plan.md](docs/plans/warehouse-m5-project-plan.md)。用户与权限 M6 见 [docs/plans/warehouse-m6-iam-plan.md](docs/plans/warehouse-m6-iam-plan.md)。**功能菜单**见 [docs/FEATURE-MENU.md](docs/FEATURE-MENU.md)。

---

## 主要功能

- **四大能力**：Unity 语义、数据质量、TC Catalog、Agent 安全（OWASP LLM）  
- **慧数助手 · 对话工作台**（`/workbench`）：多 Agent、SSE、事件卡  
- **语义自动发现 + 人工维护**：指标/维度/实体/绑定  
- **ETL DAG、Volume 摄取、治理审批、Harness 评测**

---

## 快速开始

1. 执行 `wisedata-server/src/main/resources/db/` 下 SQL（含 `schema-platform-project.sql`、`schema-platform-iam.sql`、`schema-platform-m6-ext.sql`、`schema-platform-ai-ready.sql`、`schema-harness-eval-v2.sql` 等）  
2. 配置 **`wisedata.*`**（`application.yml`），API Key：`WISEDATA_API_KEY`  
3. `mvn -pl wisedata-server spring-boot:run`  
4. `cd wisedata-front && npm run dev`；浏览器打开后 **登录**（默认 `admin` / `admin123`，可用 `WISEDATA_ADMIN_PASSWORD` 覆盖）  

`spring.application.name`: **wisedata-server**

---

## 配置前缀

YAML 根键 **`wisedata`**：`wisedata.harness`、`wisedata.warehouse`、`wisedata.security` 等。