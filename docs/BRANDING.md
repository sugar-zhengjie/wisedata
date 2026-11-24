# 慧数 WiseData — 命名规范

## 产品名称（强调智能 / AI）

| 场景 | 用法 |
|------|------|
| 中文对外 | **慧数** |
| 英文对外 | **WiseData** |
| 完整标题 | **慧数 · AI 智能数据中台** |
| 副标语 | 数据智能一体，多 Agent 领航 |
| 配置前缀（YAML） | `wisedata.*` |
| 环境变量 | `WISEDATA_API_KEY`（兼容 `SHUPILOT_API_KEY`、`DATA_AGENT_API_KEY`） |

## 工程标识

| 场景 | 用法 |
|------|------|
| Maven 父工程 | `com.wisedata:wisedata` |
| 后端模块 | `backend/` 下 `wisedata-common`、`wisedata-core`、`wisedata-harness`、`wisedata-server`、`agents/*` |
| 前端工程目录 | `frontend/`（npm 包名 `wisedata-front`） |
| Java 包名 | `com.wisedata` |
| 默认库名 | MySQL **`wise_data`**、数仓 **`wise_data_dw`**、向量 **`wise_data_vector`**（可按部署修改） |

## 常量引用

- 后端：`com.wisedata.common.brand.PlatformBranding`
- 前端：`src/brand.ts` → `BRAND`

## 配置迁移

旧 YAML 根键 `data-agent` / `shumind` / `shupilot` 请改为 **`wisedata`**；后端仅读取 `wisedata.*` 绑定（见各 `@ConfigurationProperties`）。