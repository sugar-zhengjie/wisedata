# 对话上下文与 RAG 协同架构

## 问题

- `conversation_message` **全量落库**，但此前 LLM / 混合 RAG **仅看本轮** `userMessage`，多轮澄清与指代检索弱。

## 方案总览

```mermaid
flowchart LR
  subgraph storage
    CM[conversation_message 全量]
    CS[conversation_session.slots]
  end
  subgraph per_turn
    W[ConversationContextService.buildWindow]
    R[resolveRagQuery]
    K[HarnessKnowledgeService + HybridKnowledgeRetriever]
    L[HarnessLlmService 多轮 messages]
    S[ConversationSummaryService 滚动摘要]
  end
  CM --> W
  CM --> R
  CS -->|conversationSummary| W
  CS -->|conversationSummary| R
  W --> L
  R --> K
  CM --> S
  S --> CS
```

## 三层上下文（推理侧）

| 层 | 内容 | 配置 / 存储 |
|----|------|-------------|
| **近期窗口** | 最近 N 条 `user`/`assistant` 原文进入 Chat API | `recent-message-limit`（默认 10） |
| **滚动摘要** | 窗口外历史经 LLM 压成一段话 | slot `conversationSummary` + `conversationSummaryThroughMessageId`；`summarize-after-messages`（默认 24） |
| **长期记忆** | `harness_agent_memory` 键值（偏好、数据集等） | 既有 `MemoryService` |
| **知识 RAG** | 文档/术语/Schema 片段 | `resolveRagQuery` → 混合检索；**业务逻辑仍用本轮** `userMessage`（如指标名匹配） |

**不落库删除**：摘要只写 slots，**不删** `conversation_message`。

## 管线挂接点

1. **`ContextManagerService.buildFullContext`** → `conversationWindow` 进 `constraints.fullContext`
2. **`HarnessDispatchPipeline`** → `resolveRagQuery(sessionId, message)` → `buildKnowledgePack(..., ragQuery)`
3. **`HarnessLlmService`** → System + **历史 turns** + 本轮 User
4. **`HarnessPromptComposer`** → System 中「更早对话摘要」
5. **`OrchestratorService`** → `persistTurn` 后 `maybeRefreshSummary`
6. **`WarehouseAskService`** → 建仓 plan 的 RAG 调用扩展 query；口径/置信仍用原句

## 配置（`wisedata.harness.conversation`）

```yaml
wisedata:
  harness:
    conversation:
      enabled: true
      recent-message-limit: 10
      summarize-after-messages: 24
      rolling-summary-enabled: true
      summary-max-chars: 2000
      rag-query-expansion-enabled: true
      rag-query-max-chars: 1024
```

关闭 `enabled` 即回退单轮行为（RAG 与 LLM 均不带头尾窗口）。

## 与知识 RAG 的边界

| 能力 | 输入 |
|------|------|
| **Chunk RAG** | 扩展后的 `ragQuery`（摘要 + 近期用户话 + 本轮） |
| **NL 业务规则** | 本轮 `userMessage`（建仓、指标名包含等） |
| **Chunk summary 字段** | 仍指 `knowledge_chunk.summary`，非对话摘要 |

## 相关代码

- `ConversationContextService` / `ConversationSummaryService`
- `ConversationContextProperties`
- `docs/architecture/harness.md`（Harness 总览）