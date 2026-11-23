import '@xyflow/react/dist/style.css'
import { Button, Card, Space, message } from 'antd'
import { useCallback, useEffect, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import {
  ReactFlow,
  Background,
  Controls,
  MiniMap,
  addEdge,
  useEdgesState,
  useNodesState,
  type Connection,
  type Edge,
  type Node,
} from '@xyflow/react'
import { datasetApi, etlApi } from '../api'
import type { FlowEdgeRequest, FlowNodeRequest, FlowSaveRequest } from '../api/types'
import { useAsyncAction } from '../hooks/useAsyncAction'

export default function EtlFlowGraphPage() {
  const { id } = useParams()
  const flowId = Number(id)
  const navigate = useNavigate()
  const [nodes, setNodes, onNodesChange] = useNodesState<Node>([])
  const [edges, setEdges, onEdgesChange] = useEdgesState<Edge>([])
  const [meta, setMeta] = useState<Pick<FlowSaveRequest, 'name' | 'description' | 'outputDatasetId'>>({ name: '' })
  const { withLoading, isLoading } = useAsyncAction()

  useEffect(() => {
    if (!flowId) return
    Promise.all([etlApi.getFlow(flowId), datasetApi.list()]).then(([flow]) => {
      setMeta({ name: flow.name, description: flow.description, outputDatasetId: flow.outputDatasetId })
      setNodes(
        flow.nodes.map((n) => ({
          id: n.nodeKey,
          position: { x: n.positionX ?? 80, y: n.positionY ?? 80 },
          data: {
            label: `${n.nodeName}\n${n.nodeType ?? ''}${n.targetLayer ? ` · ${n.targetLayer}` : ''}`,
          },
        })),
      )
      setEdges(
        flow.edges.map((e, i) => ({
          id: `edge-${i}`,
          source: e.fromNodeKey,
          target: e.toNodeKey,
        })),
      )
    })
  }, [flowId, setNodes, setEdges])

  const onConnect = useCallback(
    (c: Connection) => setEdges((eds) => addEdge(c, eds)),
    [setEdges],
  )

  const onSave = () =>
    withLoading('save', async () => {
      const flow = await etlApi.getFlow(flowId)
      const nodePayload: FlowNodeRequest[] = nodes.map((n) => {
        const src = flow.nodes.find((x) => x.nodeKey === n.id)
        return {
          id: src?.id,
          nodeKey: n.id,
          nodeName: src?.nodeName ?? n.id,
          nodeType: src?.nodeType ?? 'CLEAN',
          positionX: Math.round(n.position.x),
          positionY: Math.round(n.position.y),
          inputDatasetRefs: src?.inputDatasetRefs,
          prompt: src?.prompt,
          templateId: src?.templateId,
          targetLayer: src?.targetLayer,
          outputDatasetCode: src?.outputDatasetCode,
        }
      })
      const edgePayload: FlowEdgeRequest[] = edges.map((e) => ({
        fromNodeKey: e.source,
        toNodeKey: e.target,
      }))
      const payload: FlowSaveRequest = {
        id: flowId,
        ...meta,
        nodes: nodePayload,
        edges: edgePayload,
      }
      await etlApi.saveFlow(payload)
      message.success('画布已保存（逻辑变更将触发重新审批）')
    })

  return (
    <div>
      <Space style={{ marginBottom: 12 }}>
        <h2 style={{ margin: 0 }}>ETL 画布 · 流程 #{id}</h2>
        <Button type="primary" loading={isLoading('save')} onClick={onSave}>保存</Button>
        <Link to={`/etl/flows/${id}`}><Button>表格编辑</Button></Link>
        <Button onClick={() => navigate('/etl/flows')}>返回列表</Button>
      </Space>
      <Card>
        <div style={{ height: 640 }}>
          <ReactFlow
            nodes={nodes}
            edges={edges}
            onNodesChange={onNodesChange}
            onEdgesChange={onEdgesChange}
            onConnect={onConnect}
            fitView
          >
            <Background />
            <Controls />
            <MiniMap />
          </ReactFlow>
        </div>
      </Card>
    </div>
  )
}