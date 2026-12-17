import '@xyflow/react/dist/style.css'
import { Card, Table, Tabs } from 'antd'
import { useEffect, useMemo, useState } from 'react'
import { ReactFlow, Background, Controls, MiniMap, type Edge, type Node } from '@xyflow/react'
import { graphApi } from '../api'

function toFlowLayout(
  nodes: { id: string; label?: string; type?: string }[],
  edges: { from: string; to: string; relation?: string; type?: string }[],
): { nodes: Node[]; edges: Edge[] } {
  const rfNodes: Node[] = nodes.map((n, i) => ({
    id: n.id,
    position: { x: (i % 4) * 220, y: Math.floor(i / 4) * 100 },
    data: { label: `${n.label ?? n.id} (${n.type ?? ''})` },
  }))
  const rfEdges: Edge[] = edges.map((e, i) => ({
    id: `e-${i}`,
    source: e.from,
    target: e.to,
    label: e.relation ?? e.type,
  }))
  return { nodes: rfNodes, edges: rfEdges }
}

export default function ProjectGraphPage() {
  const [ods, setOds] = useState<{ nodes: Record<string, unknown>[]; edges: Record<string, unknown>[] }>({
    nodes: [],
    edges: [],
  })
  const [lineage, setLineage] = useState<{ nodes: Record<string, unknown>[]; edges: Record<string, unknown>[] }>({
    nodes: [],
    edges: [],
  })

  useEffect(() => {
    graphApi.odsSemantic().then((g) => setOds({ nodes: g.nodes ?? [], edges: g.edges ?? [] }))
    graphApi.lineage().then((g) => setLineage({ nodes: g.nodes ?? [], edges: g.edges ?? [] }))
  }, [])

  const odsFlow = useMemo(
    () =>
      toFlowLayout(
        ods.nodes as { id: string; label?: string; type?: string }[],
        ods.edges as { from: string; to: string; relation?: string }[],
      ),
    [ods],
  )

  const lineageFlow = useMemo(
    () =>
      toFlowLayout(
        lineage.nodes as { id: string; label?: string }[],
        lineage.edges as { from: string; to: string; type?: string }[],
      ),
    [lineage],
  )

  return (
    <div>
      <h2>数据血缘</h2>
      <Tabs
        items={[
          {
            key: 'ods',
            label: 'ODS 语义关系',
            children: (
              <Card>
                <div style={{ height: 520 }}>
                  <ReactFlow nodes={odsFlow.nodes} edges={odsFlow.edges} fitView>
                    <Background />
                    <Controls />
                    <MiniMap />
                  </ReactFlow>
                </div>
              </Card>
            ),
          },
          {
            key: 'lineage',
            label: '数据血缘',
            children: (
              <Card>
                <div style={{ height: 520 }}>
                  <ReactFlow nodes={lineageFlow.nodes} edges={lineageFlow.edges} fitView>
                    <Background />
                    <Controls />
                    <MiniMap />
                  </ReactFlow>
                </div>
              </Card>
            ),
          },
          {
            key: 'table',
            label: '边列表',
            children: (
              <Table
                rowKey={(_, i) => String(i)}
                dataSource={[...ods.edges, ...lineage.edges]}
                columns={[
                  { title: 'From', dataIndex: 'from' },
                  { title: 'To', dataIndex: 'to' },
                  { title: '关系', render: (_, r) => String((r as Record<string, string>).relation ?? (r as Record<string, string>).type ?? '') },
                ]}
              />
            ),
          },
        ]}
      />
    </div>
  )
}