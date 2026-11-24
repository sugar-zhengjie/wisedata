# 慧数 WiseData

**慧数**（**WiseData**）是 **AI 原生** 多 Agent **智能数据中台**：数据 + 智能 + 引擎一体，由对话工作台、Harness 编排、Unity 语义、ETL / 目录 / 质量 / 治理组成。

> 命名见 [docs/BRANDING.md](docs/BRANDING.md)。Maven 模块 `wisedata-*`、Java 包 `com.wisedata`。  
> 目录约定见 [docs/REPO-LAYOUT.md](docs/REPO-LAYOUT.md)：`backend/` · `frontend/` · `deploy/` · `docs/`。

---

## 仓库结构

| 目录 | 内容 |
|------|------|
| **backend/** | Maven 模块（server / core / harness / agents） |
| **frontend/** | React 控制台 |
| **deploy/** | 部署说明与 Compose 示例 |
| **docs/** | 架构、计划、菜单 |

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

1. 本地库初始化（`backend/wisedata-server/src/main/resources/db/`，须在 `db` 目录下执行）：`mysql-wise_data-bootstrap.sql`、`mysql-wise_data_dw-bootstrap.sql`、`postgresql-bootstrap.sql`；库名 **wise_data** / **wise_data_dw** / **wise_data_vector**；见 [deploy/README.md](deploy/README.md)  
2. 配置 **`wisedata.*`**（`backend/wisedata-server/src/main/resources/application.yml`），API Key：`WISEDATA_API_KEY`  
3. 仓库根目录：`mvn -pl backend/wisedata-server -am spring-boot:run`  
4. `cd frontend && npm run dev`；浏览器打开后 **登录**（默认 `admin` / `admin123`，可用 `WISEDATA_ADMIN_PASSWORD` 覆盖）  

**JDK 21**：IDE 报「模块未指定 JDK」见 [docs/ide-setup.md](docs/ide-setup.md)。

`spring.application.name`: **wisedata-server**

---

## 配置前缀

YAML 根键 **`wisedata`**：`wisedata.harness`、`wisedata.warehouse`、`wisedata.security` 等。