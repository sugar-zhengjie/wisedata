# Backend（慧数 WiseData）

Maven 多模块：**先导入仓库根 `pom.xml` 或本目录 `backend/pom.xml` 并 Reload Maven**（勿只打开 `wisedata-server` 单模块，否则会出现 `com.wisedata.common.*` 找不到）。

- **启动类**：`backend/wisedata-server`
- **SQL 迁移**：`wisedata-server/src/main/resources/db/`
- **配置**：`wisedata-server/src/main/resources/application.yml`（前缀 `wisedata.*`）

```bash
# 在仓库根目录
mvn -pl backend/wisedata-server -am spring-boot:run
mvn test
```

依赖关系见根 `pom.xml` 注释。

**问数 StateGraph**（Spring AI Alibaba Graph）：`agents/analytics-agent`（`AskWorkflowGraphFactory`、`AskWorkflowGraphOrchestrator`），开关 `wisedata.analytics.ask-workflow-graph-enabled`；架构说明见仓库根 [docs/architecture/harness.md](../docs/architecture/harness.md#问数-stategraphaskworkflowgraph)。