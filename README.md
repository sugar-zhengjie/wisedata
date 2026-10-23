# data-agent

多 Agent 平台，基于 Spring Boot 3.3、Spring AI 1.1.2、Spring AI Alibaba 1.1.2.3。

## 架构

前端通过 Vite 把 `/api` 代理到 `data-agent-server`。ETL 按 DAG 拓扑执行：`NORMALIZE` 做查询澄清，`CLEAN` 用 ReAct Agent 调用变换工具。业务元数据、物理数仓和向量分开存放。`agent-stub` 只依赖 `data-agent-core`，还没有接入 API。

```mermaid
flowchart TB
  fe["data-agent-front<br/>React · Vite · Ant Design :5173"]

  subgraph server["data-agent-server :8080"]
    api["REST /api · X-API-Key"]
  end

  subgraph etl["etl-agent"]
    dag["DagExecutionEngine"]
    norm["QueryClarifyNormalizeAgent<br/>NORMALIZE"]
    clean["EtlCleanAgent<br/>CLEAN · ReAct"]
    tools["EtlTransformTools"]
    py["PythonExecutor<br/>默认 Mock"]
  end

  subgraph core["data-agent-core"]
    srcSvc["数据源"]
    dsSvc["数据集与数仓"]
    know["知识库<br/>术语 · 文档 · Schema"]
    models["模型注册<br/>OpenAI · DashScope"]
    common["data-agent-common"]
  end

  stub["agent-stub"]

  mysql[("MySQL ai_agent<br/>业务元数据")]
  dw[("MySQL ai_agent_dw<br/>物理表")]
  pg[("PostgreSQL ai_agent_vector<br/>pgvector")]
  files["./data/knowledge"]
  jdbc[("外部 JDBC 数据源")]
  llm["Chat / Embedding"]

  fe -->|代理 /api| api
  api --> srcSvc
  api --> dsSvc
  api --> dag
  api --> know
  api --> models
  dag --> norm
  dag --> clean
  clean --> tools
  tools --> py
  norm --> know
  norm --> models
  clean --> know
  clean --> models
  stub -.->|模块依赖，未接入 API| core
  srcSvc --> jdbc
  srcSvc --> mysql
  dsSvc --> mysql
  dsSvc --> dw
  know --> mysql
  know --> pg
  know --> files
  models --> mysql
  models --> llm
  dag --> mysql
  dag --> dw
```

## 模块结构

- `data-agent-common` - 通用工具与枚举
- `data-agent-core` - 数据源、数据集、知识库、模型注册
- `agents/etl-agent` - ETL 清洗 Agent（DAG + Tools）
- `agents/agent-stub` - 后续 Agent 扩展占位
- `data-agent-server` - REST API 启动模块

## 快速开始

1. 创建 MySQL 库 `ai_agent`，执行 `data-agent-server/src/main/resources/db/schema.sql`
2. 创建 MySQL 数仓库 `ai_agent_dw`（物理表由应用按 `{layer}_{code}` 自动创建，见 `warehouse-init.sql`）
3. 创建 PostgreSQL 库 `ai_agent_vector`，执行 `data-agent-server/src/main/resources/db/vector-init.sql`
4. 在 `/api/models` 配置 CHAT 与 EMBEDDING 模型（向量维度需与 `vector-init.sql` 中 `vector(N)` 一致）
5. 配置 `application.yml` 中的数据库连接
6. 启动：`mvn -pl data-agent-server spring-boot:run`
7. API 文档：http://localhost:8080/swagger-ui.html

## 主要 API

| 路径 | 说明 |
|------|------|
| `/api/datasources` | 数据源管理 |
| `/api/datasets` | ODS 数据集、导入、同步 |
| `/api/etl/flows` | DAG 流程 CRUD |
| `/api/etl/flows/{id}/run` | 全量运行 |
| `/api/etl/flows/{id}/preview` | 预览（100行） |
| `/api/knowledge/*` | 术语/文档/Schema 向量 |
| `/api/models` | Chat/Embedding/Rerank 模型配置 |
| `/api/etl/jobs` | 运行监控 |
