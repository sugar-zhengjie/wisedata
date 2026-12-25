# 仓库目录说明

慧数 WiseData 采用 **四层根目录**，便于分工与 CI：

```
data-agent/
├── backend/          # Java / Maven 多模块（Spring Boot 入口 wisedata-server）
├── frontend/         # React + Vite 控制台（npm 包名仍为 wisedata-front）
├── deploy/           # 部署脚本、Docker Compose 模板、环境说明
├── docs/             # 架构、计划、菜单、品牌
├── pom.xml           # Maven 聚合（modules 指向 backend/*）
└── README.md
```

## backend/

| 模块 | 说明 |
|------|------|
| `wisedata-common` | 公共类型、上下文 |
| `wisedata-core` | 域服务、Mapper、RAG |
| `wisedata-harness` | 会话、编排、护栏、评测 |
| `agents/*` | 各 Specialist Facade |
| `wisedata-server` | REST/SSE、配置、`src/main/resources/db`（见 [DATABASE.md](DATABASE.md)） |

构建与运行（在仓库根目录）：

```bash
mvn test
mvn -pl backend/wisedata-server -am spring-boot:run
```

模块 **artifactId** 未改，`mvn -pl wisedata-server` 仍可用。

## frontend/

单页应用，开发代理指向后端 `8080`。

```bash
cd frontend && npm install && npm run dev
```

## deploy/

运行说明与演示 fixture；数据库见 [DATABASE.md](DATABASE.md)。生产环境请替换连接串与密钥。

## docs/

产品与工程文档；**不**放运行时配置。