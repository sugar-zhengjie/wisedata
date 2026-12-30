# 本地数据库安装（Docker Desktop / Windows）

在已安装 **Docker Desktop for Windows** 的前提下，用容器跑 WiseData 需要的 **MySQL**、**PostgreSQL（pgvector）** 和 **Redis**，无需在 Windows 本机单独安装数据库安装包。

应用默认连接见 [`application.yml`](../backend/wisedata-server/src/main/resources/application.yml)：

| 服务 | 库/用途 | 宿主机连接 | 默认账号 |
|------|---------|------------|----------|
| MySQL 8 | `wise_data`（业务元数据） | `localhost:3306` | `root` / `root` |
| MySQL 8 | `wise_data_dw`（数仓，同实例第二库） | 同上 | `root` / `root` |
| PostgreSQL 16 + pgvector | `wise_data_vector`（向量/RAG） | `localhost:5433` | `postgres` / `postgres` |
| Redis 7.4 | 缓存 / 可选 Ask Graph checkpoint | `localhost:63793` | 无密码（仅开发，见 `deploy/redis/conf/redis.conf`） |

业务库初始化脚本说明见 **[DATABASE.md](./DATABASE.md)**。

---

## 1. 前置条件

1. 安装并启动 **Docker Desktop**（Settings → General → 勾选 **Use the WSL 2 based engine** 推荐）。
2. 确认 Docker 可用：

```powershell
docker version
docker compose version
```

3. 端口未被占用：`3306`、`5433`、`63793`。若冲突，可改 compose / `docker run` 的宿主机端口，并同步应用配置。

---

## 2. 一键启动三个服务

在仓库根目录：

```powershell
cd c:\workspace-github\wisedata\deploy
docker compose -f docker-compose.local.yml up -d
```

查看状态：

```powershell
docker compose -f docker-compose.local.yml ps
docker compose -f docker-compose.local.yml logs -f mysql
```

停止（保留数据卷）：

```powershell
docker compose -f docker-compose.local.yml stop
```

停止并删除容器（**数据卷仍保留**）：

```powershell
docker compose -f docker-compose.local.yml down
```

删除容器 **且** 清空数据（慎用）：

```powershell
docker compose -f docker-compose.local.yml down -v
```

---

## 3. 初始化 MySQL（业务库 + 数仓库）

等待 MySQL 健康检查通过（约 30～60 秒），再执行引导脚本。

脚本目录：

`backend\wisedata-server\src\main\resources\db\`

### 3.1 用容器内 mysql 客户端（推荐，无需本机装 MySQL）

```powershell
$DbDir = "c:\workspace-github\wisedata\backend\wisedata-server\src\main\resources\db"

# 业务库 wise_data（基线 + 增量）
Get-Content "$DbDir\mysql-wise_data-bootstrap.sql" -Raw | docker exec -i wisedata-mysql mysql -uroot -proot

# 数仓库 wise_data_dw（仅建库，表由应用按需创建）
Get-Content "$DbDir\mysql-wise_data_dw-bootstrap.sql" -Raw | docker exec -i wisedata-mysql mysql -uroot -proot
```

若 `Get-Content` 遇编码问题，可先进入容器交互执行：

```powershell
docker exec -it wisedata-mysql bash
mysql -uroot -proot < /path/not/mounted  # 镜像内无脚本时需用管道方式，仍建议用上面 PowerShell 管道
```

### 3.2 已有库只补增量

```powershell
Get-Content "$DbDir\schema-migrations-v1.0.sql" -Raw | docker exec -i wisedata-mysql mysql -uroot -proot wise_data
```

### 3.3 用图形客户端（DBeaver / DataGrip）

| 项 | 值 |
|----|-----|
| 类型 | MySQL |
| Host | `127.0.0.1` |
| Port | `3306` |
| User / Password | `root` / `root` |
| 数据库 | `wise_data` 或 `wise_data_dw` |

DBeaver 执行 SQL 时注意 **[DATABASE.md](./DATABASE.md)** 中「勿整文件执行 PREPARE 段」的说明。

---

## 4. 初始化 PostgreSQL（向量库）

容器已创建数据库 `wise_data_vector`。只需执行 pgvector 引导脚本：

```powershell
$DbDir = "c:\workspace-github\wisedata\backend\wisedata-server\src\main\resources\db"
Get-Content "$DbDir\postgresql-bootstrap.sql" -Raw | docker exec -i wisedata-postgres psql -U postgres -d wise_data_vector
```

验证扩展：

```powershell
docker exec -it wisedata-postgres psql -U postgres -d wise_data_vector -c "\dx"
```

应能看到 `vector`。

DBeaver 连接：

| 项 | 值 |
|----|-----|
| 类型 | PostgreSQL |
| Host | `127.0.0.1` |
| Port | **`5433`**（不是 5432） |
| Database | `wise_data_vector` |
| User / Password | `postgres` / `postgres` |

---

## 5. Redis

配置与数据目录在仓库内（换机器克隆即可，不必再用 `D:/javaAll/...`）：

| 用途 | 路径 |
|------|------|
| 配置文件 | `deploy/redis/conf/redis.conf` |
| 持久化 AOF | `deploy/redis/data/` |

### 5.1 只跑 Redis（一条 `docker run`，推荐熟手）

在 **`deploy`** 目录下执行。

> **注意**：在 **PowerShell** 里不要用 CMD 的 `^` 和 `%cd%`，否则会报「一元运算符 `--`」等错误。请用下面 **PowerShell** 写法；只有 **cmd.exe** 才用 `^` / `%cd%`。

**PowerShell（推荐，一行最简单）：**

```powershell
cd c:\workspace-github\wisedata\deploy
docker pull redis:7.4
docker run -d --name redis-63793 -p 63793:6379 -v "${PWD}/redis/conf:/etc/redis" -v "${PWD}/redis/data:/data" --restart=always --privileged=true redis:7.4 redis-server /etc/redis/redis.conf
```

**PowerShell 多行**（续行符是反引号 `` ` ``，不是 `^`）：

```powershell
docker run -d `
  --name redis-63793 `
  -p 63793:6379 `
  -v "${PWD}/redis/conf:/etc/redis" `
  -v "${PWD}/redis/data:/data" `
  --restart=always `
  --privileged=true `
  redis:7.4 `
  redis-server /etc/redis/redis.conf
```

**cmd.exe**（在 `deploy` 目录下，`^` 续行）：

```bat
docker pull redis:7.4
docker run -d ^
  --name redis-63793 ^
  -p 63793:6379 ^
  -v %cd%/redis/conf:/etc/redis ^
  -v %cd%/redis/data:/data ^
  --restart=always ^
  --privileged=true ^
  redis:7.4 ^
  redis-server /etc/redis/redis.conf
```

验证：

```powershell
docker exec -it redis-63793 redis-cli ping
```

应返回 `PONG`。本机连接：**`127.0.0.1:63793`**。

已存在同名容器时先删再起：

```powershell
docker rm -f redis-63793
```

### 5.2 和 MySQL、PostgreSQL 一起起

`docker-compose.local.yml` 里 Redis 段与上面一致（镜像 `redis:7.4`、端口 `63793`、挂载 `./redis/conf` 与 `./redis/data`）：

```powershell
cd c:\workspace-github\wisedata\deploy
docker compose -f docker-compose.local.yml up -d redis
```

### 与 WiseData 的关系

- 问数 **StateGraph checkpoint** 默认 `wisedata.analytics.ask-graph-checkpoint-saver: redis`，经 **Redisson** 连 `spring.data.redis`（`localhost:63793`）。
- 启动日志出现 `Ask Graph checkpoint: RedisSaver (Redisson)` 表示已接上；若 Redis 未起会告警并 **回退 MemorySaver**（见 `ask-graph-checkpoint-redis-fallback`）。
- Redisson 地址等价于 `redis://127.0.0.1:63793`（宿主机端口 **63793** → 容器 6379）。
- 生产请在 `redis.conf` 里设 `requirepass`，并同步 `spring.data.redis.password`，不要对公网暴露端口。

---

## 6. 与应用配置对齐

[`application.yml`](../backend/wisedata-server/src/main/resources/application.yml) 片段：

```yaml
spring.data.redis.host: localhost
spring.data.redis.port: 63793
spring.datasource.url: jdbc:mysql://localhost:3306/wise_data?...
wisedata.analytics.ask-graph-checkpoint-saver: redis
wisedata.warehouse.url: jdbc:mysql://localhost:3306/wise_data_dw?...
wisedata.pgvector.url: jdbc:postgresql://localhost:5433/wise_data_vector
```

修改 Docker 端口或密码后，请同步上述 URL 或通过环境变量覆盖（按你们部署习惯配置 `SPRING_DATASOURCE_*`、`WISEDATA_*` 等）。

启动后端（JDK 21，仓库根目录）：

```powershell
mvn -pl backend/wisedata-server -am spring-boot:run
```

健康检查：`http://localhost:8080/actuator/health`（若已开放）。

---

## 7. 常见问题（Windows + Docker Desktop）

| 现象 | 处理 |
|------|------|
| `port is already allocated` | 本机已有 MySQL/Redis/Postgres 占用端口；停掉本机服务或改 compose 宿主机端口。 |
| MySQL 容器反复重启 | 看 `docker logs wisedata-mysql`；常见为内存不足，Docker Desktop → Resources 调高内存。 |
| `SOURCE` 失败 / 找不到文件 | bootstrap 依赖 `schema-wise_data-base.sql` 等同目录文件；务必在 **db 目录完整** 的前提下用管道导入整份 `mysql-wise_data-bootstrap.sql`。 |
| 连 PostgreSQL 失败 | 确认用 **5433**；容器内仍是 5432。 |
| WSL 与路径 | 脚本用 `Get-Content` 管道即可，不依赖挂载 db 目录进容器。 |
| 中文乱码 | MySQL 已设 `utf8mb4`；PowerShell 建议 `Get-Content -Encoding UTF8`。 |

---

## 8. 文件索引

| 文件 | 说明 |
|------|------|
| [deploy/docker-compose.local.yml](../deploy/docker-compose.local.yml) | 本地三件套（推荐） |
| [deploy/redis/conf/redis.conf](../deploy/redis/conf/redis.conf) | Redis 配置 |
| [deploy/docker-compose.example.yml](../deploy/docker-compose.example.yml) | 旧示例拓扑，端口与单机双库策略请以 `local` 为准 |
| [docs/DATABASE.md](./DATABASE.md) | SQL 脚本与迁移说明 |
| [deploy/README.md](../deploy/README.md) | 部署总览 |

---

## 9. 与 stock-screener 等其它项目共存

若同级项目占用其他端口，与 WiseData 默认 **3306 / 5433 / 63793** 错开即可。多套 Redis 时主机端口不要重复（例如再起一个可映射 `63794:6379`）。