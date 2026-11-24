# Backend（慧数 WiseData）

Maven 多模块，根 `pom.xml` 在仓库上一级目录。

- **启动类**：`backend/wisedata-server`
- **SQL 迁移**：`wisedata-server/src/main/resources/db/`
- **配置**：`wisedata-server/src/main/resources/application.yml`（前缀 `wisedata.*`）

```bash
# 在仓库根目录
mvn -pl backend/wisedata-server -am spring-boot:run
mvn test
```

依赖关系见根 `pom.xml` 注释。