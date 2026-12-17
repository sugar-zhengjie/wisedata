import { Background, Controls, MiniMap, ReactFlow, type Edge, type Node, type NodeProps } from '@xyflow/react'
import '@xyflow/react/dist/style.css'
import { Tag, Typography } from 'antd'
import { useMemo } from 'react'
import type { WorkflowTraceNode } from '../../api/types'

const STATUS_COLOR: Record<string, string> = {
  success: '#52c41a',
  failed: '#ff4d4f',
  running: '#1677ff',
  skipped: '#bfbfbf',
  waiting_user: '#faad14',
  pending: '#d9d9d9',
}

const KIND_HINT: Record<string, string> = {
  route: '路由',
  orchestrator: '编排',
  agent: 'Agent',
  planner_readiness: '就绪',
  rag_hybrid: 'RAG',
  rag_vector: '向量',
  rag_bm25: 'BM25',
  rag_fuse: '融合',
  rag_rerank: 'Rerank',
  knowledge_pack: '知识包',
  semantic_nl2sql: '语义',
  sql_execute: 'SQL',
  chart_build: '图表',
  phase: '阶段',
}

type TraceNodeData = {
  label: string
  kind: string
  status: string
  summary?: string
  durationMs?: number
}

function nodeColor(status: string): string {
  return STATUS_COLOR[status] ?? '#8c8c8c'
}

function layoutTrace(nodes: WorkflowTraceNode[]): { flowNodes: Node<TraceNodeData>[]; edges: Edge[] } {
  const byId = new Map(nodes.map((n) => [n.id, n]))
  const depthMemo = new Map<string, number>()

  function depth(id: string): number {
    const cached = depthMemo.get(id)
    if (cached != null) return cached
    const n = byId.get(id)
    if (!n?.parentId) {
      depthMemo.set(id, 0)
      return 0
    }
    const d = depth(n.parentId) + 1
    depthMemo.set(id, d)
    return d
  }

  const rows = new Map<number, number>()
  const flowNodes: Node<TraceNodeData>[] = nodes.map((n) => {
    const d = depth(n.id)
    const row = rows.get(d) ?? 0
    rows.set(d, row + 1)
    return {
      id: n.id,
      position: { x: d * 200, y: row * 88 },
      data: {
        label: n.label,
        kind: n.kind,
        status: n.status,
        summary: n.summary,
        durationMs: n.durationMs,
      },
      style: {
        border: `2px solid ${nodeColor(n.status)}`,
        borderRadius: 8,
        padding: 8,
        width: 176,
        fontSize: 12,
        background: '#fff',
      },
    }
  })

  const edges: Edge[] = nodes
    .filter((n) => n.parentId && byId.has(n.parentId))
    .map((n) => ({
      id: `e-${n.parentId}-${n.id}`,
      source: n.parentId!,
      target: n.id,
      animated: n.status === 'running',
      style: { stroke: nodeColor(n.status) },
    }))

  return { flowNodes, edges }
}

function TraceNodeCard({ data }: NodeProps<Node<TraceNodeData>>) {
  if (!data) return null
  return (
    <div>
      <Typography.Text strong style={{ fontSize: 12 }}>
        {data.label}
      </Typography.Text>
      <div style={{ marginTop: 4 }}>
        <Tag style={{ fontSize: 10, marginInlineEnd: 4 }}>{KIND_HINT[data.kind] ?? data.kind}</Tag>
        <Tag color={data.status === 'success' ? 'success' : data.status === 'failed' ? 'error' : 'processing'} style={{ fontSize: 10 }}>
          {data.status}
        </Tag>
      </div>
      {data.summary ? (
        <Typography.Text type="secondary" style={{ fontSize: 10, display: 'block', marginTop: 4 }} ellipsis>
          {data.summary}
        </Typography.Text>
      ) : null}
      {data.durationMs != null ? (
        <Typography.Text type="secondary" style={{ fontSize: 10 }}>
          {data.durationMs} ms
        </Typography.Text>
      ) : null}
    </div>
  )
}

const nodeTypes = { trace: TraceNodeCard }

export default function WorkflowGraphView({ trace }: { trace: WorkflowTraceNode[] }) {
  const { flowNodes, edges } = useMemo(() => layoutTrace(trace), [trace])

  if (!trace.length) {
    return (
      <Typography.Text type="secondary" style={{ fontSize: 12 }}>
        暂无细粒度追踪（发送问数问题后将展示 Agent、RAG、Rerank、语义 SQL 等节点）。
      </Typography.Text>
    )
  }

  return (
    <div style={{ height: 360, border: '1px solid #f0f0f0', borderRadius: 8 }}>
      <ReactFlow
        nodes={flowNodes.map((n) => ({ ...n, type: 'trace' }))}
        edges={edges}
        nodeTypes={nodeTypes}
        fitView
        fitViewOptions={{ padding: 0.2 }}
        nodesDraggable={false}
        nodesConnectable={false}
        elementsSelectable={false}
        proOptions={{ hideAttribution: true }}
      >
        <Background gap={12} size={1} />
        <MiniMap pannable zoomable />
        <Controls showInteractive={false} />
      </ReactFlow>
    </div>
  )
}