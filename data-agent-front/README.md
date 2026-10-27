# data-agent Frontend

React + Vite + Ant Design 管理控制台，对接 `data-agent-server` 全部 REST API。

## 启动

```bash
cd data-agent-front
npm install
cp .env.example .env   # 可选，配置 API Key
npm run dev
```

浏览器访问 http://localhost:5173 ，开发环境通过 Vite 代理转发 `/api` → `http://localhost:8080`。

## API Key

后端默认开启 `X-API-Key` 鉴权。页面右上角可配置，或与后端 `data-agent.security.api-key` 保持一致（默认 `dev-api-key-change-me`）。

## 功能模块

| 页面 | 接口 |
|------|------|
| 概览 | 各模块列表统计 |
| 数据源 | CRUD、连接测试、表列表 |
| 数据集 | CRUD、ODS 注册、CSV/Excel 导入、同步、预览、Schema Reindex |
| ETL 流程 | 流程 CRUD、节点/边编辑、全量运行、预览 |
| ETL 作业 | 作业列表、详情、取消 |
| 业务术语 | CRUD、向量检索 |
| 知识文档 | 上传、Schema 检索/Reindex |
| 模型配置 | CRUD |

## 构建

```bash
npm run build
```

产物在 `dist/`，可部署到任意静态服务器，需配置反向代理将 `/api` 转发到后端。
