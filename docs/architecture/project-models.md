# 项目级模型配置

## 存储

表 `ai_model_config` 增加 **`project_id`**，唯一键 `(project_id, name)`。

| 类型 | CHAT / EMBEDDING / RERANK |
|------|---------------------------|
| 默认 | 每项目每类型至多一个 `is_default=1` |
| API | `GET/POST/DELETE /api/models`（随 `X-Project-Code`） |

## 解析顺序（运行时）

`AiModelRegistry.getDefault(type)`：

1. 当前项目：默认且启用 → 否则任意启用  
2. 若无：**回退默认项目** `project_id=1`  
3. 仍无：业务异常，提示在「模型配置」页维护  

向量库 `VectorStore` 按 **当前项目 embedding 配置 id** 缓存多实例。

## 基础设置引导

| 场景 | 行为 |
|------|------|
| 平台新建项目 | `ProjectModelBootstrapService.bootstrapNewProject` 从 id=1 复制（含密文 Key） |
| 手动补全 | `POST /api/models/bootstrap-from-default`（仅当当前项目尚无配置） |
| 状态 | `GET /api/models/project-status` |

## 迁移

执行 `mysql-wise_data-bootstrap.sql`（内含 `schema-wise_data-base.sql` 的 **schema-platform-model-project** 段）。