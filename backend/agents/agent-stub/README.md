# Agent Stub Module

占位模块，用于后续扩展其他 Agent（如 Analysis Agent、Report Agent 等）。

## 扩展步骤

1. 在 `agents/` 下创建新子模块，例如 `analysis-agent`
2. 依赖 `wisedata-core`
3. 在 `backend/wisedata-server/pom.xml` 中添加模块依赖
4. 使用独立包名，如 `com.wisedata.analysis`

## 当前 Agent

- **etl-agent**: ETL 数据清洗 DAG Agent
