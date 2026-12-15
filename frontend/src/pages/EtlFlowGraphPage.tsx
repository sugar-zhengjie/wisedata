import '@xyflow/react/dist/style.css'
import {
  AppstoreAddOutlined,
  DeleteOutlined,
  EyeOutlined,
  PlayCircleOutlined,
  RobotOutlined,
  SaveOutlined,
  SendOutlined,
  TableOutlined,
} from '@ant-design/icons'
import {
  Alert,
  Button,
  Card,
  Drawer,
  Form,
  Input,
  Select,
  Space,
  Tabs,
  Tag,
  Typography,
  message,
} from 'antd'
import { useCallback, useEffect, useMemo, useRef, useState, type Dispatch, type SetStateAction } from 'react'
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom'
import {
  ReactFlow,
  ReactFlowProvider,
  Background,
  Controls,
  MiniMap,
  Panel,
  addEdge,
  useEdgesState,
  useNodesState,
  type Connection,
  type Edge,
  type Node,
} from '@xyflow/react'
import { etlFlowNodeTypes, type EtlCanvasNodeData } from '../components/etl/EtlFlowCanvasNode'
import { ETL_NODE_GROUPS, ETL_NODE_TYPES, etlNodeMeta, etlNodeSelectOptions } from '../components/etl/etlNodeMeta'
import QueryPreviewTable from '../components/QueryPreviewTable'
import type { EtlNodeTypeCode } from '../components/etl/etlNodeMeta'
import { datasetApi, etlApi } from '../api'
import type {
  ConversationMessage,
  DsDataset,
  EtlFlowNode,
  FlowDetailResponse,
  FlowEdgeRequest,
  FlowNodeRequest,
  FlowSaveRequest,
  PreviewResult,
} from '../api/types'
import { useAsyncAction } from '../hooks/useAsyncAction'
import { useCapabilities } from '../hooks/useCapabilities'

function toCanvasNode(cfg: FlowNodeRequest): Node<EtlCanvasNodeData> {
  return {
    id: cfg.nodeKey,
    type: 'etl',
    position: { x: cfg.positionX ?? 80, y: cfg.positionY ?? 80 },
    data: {
      nodeKey: cfg.nodeKey,
      nodeName: cfg.nodeName,
      nodeType: cfg.nodeType,
      targetLayer: cfg.targetLayer,
    },
  }
}

/** 解析路由中的流程 ID；无效时返回 null（含 URL 中的字面量 undefined） */
function parseFlowRouteId(id: string | undefined): number | null {
  if (!id || id === 'new' || id === 'undefined' || id === 'null') {
    return null
  }
  const n = Number(id)
  if (!Number.isFinite(n) || n <= 0) {
    return null
  }
  return n
}

/** 新节点落在面板右侧，避免被左上角「添加节点」卡片挡住 */
function defaultNodePosition(index: number): { x: number; y: number } {
  const col = index % 3
  const row = Math.floor(index / 3)
  return { x: 320 + col * 240, y: 90 + row * 160 }
}

function applyFlowDetailToCanvas(
  flow: FlowDetailResponse,
  form: { setFieldsValue: (v: Partial<FlowSaveRequest>) => void },
  setNodeConfigs: Dispatch<SetStateAction<Record<string, FlowNodeRequest>>>,
  setNodes: Dispatch<SetStateAction<Node<EtlCanvasNodeData>[]>>,
  setEdges: Dispatch<SetStateAction<Edge[]>>,
  setFlowStatus: (s: string | undefined) => void,
) {
  form.setFieldsValue({
    id: flow.id,
    name: flow.name,
    description: flow.description,
    outputDatasetId: flow.outputDatasetId,
  })
  setFlowStatus(flow.status)
  const configs: Record<string, FlowNodeRequest> = {}
  flow.nodes.forEach((n) => {
    configs[n.nodeKey] = {
      id: n.id,
      nodeKey: n.nodeKey,
      nodeName: n.nodeName,
      nodeType: n.nodeType,
      positionX: n.positionX,
      positionY: n.positionY,
      inputDatasetRefs: n.inputDatasetRefs,
      prompt: n.prompt,
      templateId: n.templateId,
      targetLayer: n.targetLayer,
      outputDatasetCode: n.outputDatasetCode,
    }
  })
  setNodeConfigs(configs)
  setNodes(flow.nodes.map((n) => toCanvasNode(configs[n.nodeKey])))
  setEdges(
    flow.edges.map((e, i) => ({
      id: `e-${e.fromNodeKey}-${e.toNodeKey}-${i}`,
      source: e.fromNodeKey,
      target: e.toNodeKey,
      animated: true,
    })),
  )
}

function parseDatasetRefs(raw?: string): number[] {
  if (!raw?.trim()) return []
  try {
    const parsed = JSON.parse(raw) as unknown
    if (Array.isArray(parsed)) {
      return parsed.filter((x): x is number => typeof x === 'number')
    }
  } catch {
    /* ignore */
  }
  return []
}

export default function EtlFlowGraphPage() {
  const { id: routeId } = useParams()
  const isNew = routeId === undefined || routeId === 'new'
  const flowId = isNew ? null : parseFlowRouteId(routeId)
  const navigate = useNavigate()
  const location = useLocation()
  const [form] = Form.useForm<FlowSaveRequest>()
  const [nodes, setNodes, onNodesChange] = useNodesState<Node<EtlCanvasNodeData>>([])
  const [edges, setEdges, onEdgesChange] = useEdgesState<Edge>([])
  const [nodeConfigs, setNodeConfigs] = useState<Record<string, FlowNodeRequest>>({})
  const [datasets, setDatasets] = useState<DsDataset[]>([])
  const [loading, setLoading] = useState(() => !isNew && flowId != null)
  const [selectedKey, setSelectedKey] = useState<string | null>(null)
  const [nodeForm] = Form.useForm<FlowNodeRequest>()
  const { withLoading, isLoading } = useAsyncAction()
  const { can } = useCapabilities()
  const watchedNodeType = Form.useWatch('nodeType', nodeForm)
  const [flowStatus, setFlowStatus] = useState<string | undefined>('DRAFT')
  const [aiOpen, setAiOpen] = useState(false)
  const [aiTab, setAiTab] = useState<'generate' | 'chat'>('generate')
  const [aiForm] = Form.useForm<{ name?: string; message: string; datasetIds?: number[] }>()
  const [chatInput, setChatInput] = useState('')
  const [chatMessages, setChatMessages] = useState<ConversationMessage[]>([])
  const [pendingDraft, setPendingDraft] = useState<FlowSaveRequest | null>(null)
  const [previewOpen, setPreviewOpen] = useState(false)
  const [previewResult, setPreviewResult] = useState<PreviewResult | null>(null)
  const [legacyIo, setLegacyIo] = useState(false)

  const selectedConfig = selectedKey ? nodeConfigs[selectedKey] : undefined
  /** 避免 addNode 等本地改动画布时因 effect 依赖变化再次 getFlow 覆盖编辑 */
  const loadedFlowKeyRef = useRef<string | null>(null)

  useEffect(() => {
    datasetApi.list().then(setDatasets)
  }, [])

  useEffect(() => {
    const loadKey = isNew ? 'new' : flowId != null ? String(flowId) : 'invalid'
    if (loadedFlowKeyRef.current === loadKey) {
      return
    }

    if (isNew) {
      form.setFieldsValue({ name: '', description: '' })
      setLoading(false)
      loadedFlowKeyRef.current = 'new'
      return
    }
    if (flowId == null) {
      setLoading(false)
      message.error('流程 ID 无效，请从列表重新打开')
      navigate('/etl/flows', { replace: true })
      return
    }
    setLoading(true)
    etlApi
      .getFlow(flowId)
      .then((flow) => {
        applyFlowDetailToCanvas(flow, form, setNodeConfigs, setNodes, setEdges, setFlowStatus)
        const hasInput = flow.nodes.some((n) => n.nodeType === 'INPUT')
        const hasOutput = flow.nodes.some((n) => n.nodeType === 'OUTPUT')
        setLegacyIo(!(hasInput && hasOutput))
        loadedFlowKeyRef.current = String(flowId)
      })
      .catch(() => {
        message.error('加载流程失败')
        navigate('/etl/flows', { replace: true })
      })
      .finally(() => setLoading(false))
    // eslint-disable-next-line react-hooks/exhaustive-deps -- 仅随路由流程 id 加载一次，勿在本地改节点时重拉
  }, [flowId, isNew])

  useEffect(() => {
    const st = location.state as { openAi?: boolean } | null
    if (st?.openAi) {
      setAiOpen(true)
    }
  }, [location.state])

  useEffect(() => {
    if (flowId != null && aiOpen && aiTab === 'chat') {
      void etlApi.listFlowChatMessages(flowId).then(setChatMessages).catch(() => setChatMessages([]))
    }
  }, [flowId, aiOpen, aiTab])

  useEffect(() => {
    if (!selectedKey) {
      return
    }
    const cfg = nodeConfigs[selectedKey]
    if (cfg) {
      nodeForm.setFieldsValue(cfg)
    }
    // 仅在切换选中节点时灌表，避免「应用」后重置表单
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selectedKey])

  const upsertCanvasNode = useCallback(
    (key: string, cfg: FlowNodeRequest) => {
      setNodes((nds) => {
        const existing = nds.find((n) => n.id === key)
        const canvasNode = toCanvasNode({ ...cfg, nodeKey: key })
        if (!existing) {
          return [...nds, canvasNode]
        }
        return nds.map((n) =>
          n.id === key
            ? {
                ...n,
                position: canvasNode.position,
                data: canvasNode.data,
              }
            : n,
        )
      })
    },
    [setNodes],
  )

  const focusCanvasNode = useCallback((nodeId: string) => {
    requestAnimationFrame(() => {
      const el = document.querySelector(`[data-id="${nodeId}"]`)
      el?.scrollIntoView({ block: 'nearest', inline: 'nearest' })
    })
  }, [])

  const syncNodeVisual = useCallback(
    (key: string, patch: Partial<FlowNodeRequest>) => {
      setNodeConfigs((prev) => {
        const merged = { ...prev[key], ...patch, nodeKey: key }
        upsertCanvasNode(key, merged)
        return { ...prev, [key]: merged }
      })
    },
    [upsertCanvasNode],
  )

  const onConnect = useCallback(
    (c: Connection) => setEdges((eds) => addEdge({ ...c, animated: true }, eds)),
    [setEdges],
  )

  const addNode = (nodeType: EtlNodeTypeCode) => {
    const meta = etlNodeMeta(nodeType)
    const index = Object.keys(nodeConfigs).length
    const key = `node_${Date.now()}`
    const position = defaultNodePosition(index)
    const cfg: FlowNodeRequest = {
      nodeKey: key,
      nodeName: `${meta.defaultNodeName} ${index + 1}`,
      nodeType,
      positionX: position.x,
      positionY: position.y,
    }
    setNodeConfigs((prev) => ({ ...prev, [key]: cfg }))
    upsertCanvasNode(key, cfg)
    setSelectedKey(key)
    focusCanvasNode(key)
  }

  const removeSelectedNode = () => {
    if (!selectedKey) return
    setNodeConfigs((prev) => {
      const next = { ...prev }
      delete next[selectedKey]
      return next
    })
    setNodes((nds) => nds.filter((n) => n.id !== selectedKey))
    setEdges((eds) => eds.filter((e) => e.source !== selectedKey && e.target !== selectedKey))
    setSelectedKey(null)
  }

  const onNodeFormSave = async () => {
    if (!selectedKey) return
    const values = await nodeForm.validateFields()
    const merged: FlowNodeRequest = {
      ...nodeConfigs[selectedKey],
      ...values,
      nodeKey: selectedKey,
    }
    setNodeConfigs((prev) => ({ ...prev, [selectedKey]: merged }))
    upsertCanvasNode(selectedKey, merged)
    focusCanvasNode(selectedKey)
    message.success('节点已显示在画布上，请点击顶部「保存流程」写入服务器')
  }

  const onSave = () =>
    withLoading('save', async () => {
      const base = await form.validateFields()
      const nodePayload: FlowNodeRequest[] = nodes.map((n) => {
        const cfg = nodeConfigs[n.id]
        return {
          ...cfg,
          nodeKey: n.id,
          positionX: Math.round(n.position.x),
          positionY: Math.round(n.position.y),
        }
      })
      const edgePayload: FlowEdgeRequest[] = edges.map((e) => ({
        fromNodeKey: String(e.source),
        toNodeKey: String(e.target),
      }))
      const payload: FlowSaveRequest = {
        ...base,
        id: isNew ? undefined : flowId ?? undefined,
        nodes: nodePayload,
        edges: edgePayload,
      }
      const saved = await etlApi.saveFlow(payload)
      message.success('流程已保存（逻辑变更将触发重新审批）')
      const savedId = saved?.id
      if (savedId != null) {
        if (isNew || savedId !== flowId) {
          loadedFlowKeyRef.current = null
          navigate(`/etl/flows/${savedId}`, { replace: true })
        }
      } else if (isNew) {
        message.warning('已保存，但未返回流程 ID，请到列表中点击「设计」进入')
        navigate('/etl/flows')
      }
    })

  const datasetOptions = useMemo(
    () => datasets.filter((d) => d.id != null).map((d) => ({ value: d.id as number, label: `${d.name} (${d.code})` })),
    [datasets],
  )

  const applyDraftToCanvas = (draft: FlowSaveRequest) => {
    const detail: FlowDetailResponse = {
      id: draft.id,
      name: draft.name,
      description: draft.description,
      outputDatasetId: draft.outputDatasetId,
      status: flowStatus,
      nodes: (draft.nodes ?? []) as EtlFlowNode[],
      edges: (draft.edges ?? []).map((e) => ({
        fromNodeKey: e.fromNodeKey,
        toNodeKey: e.toNodeKey,
      })),
    }
    applyFlowDetailToCanvas(detail, form, setNodeConfigs, setNodes, setEdges, setFlowStatus)
    loadedFlowKeyRef.current = null
    setLegacyIo(false)
    setPendingDraft(null)
    message.info('已应用 AI 建议到画布，请点击「保存流程」写入服务器')
  }

  const onAiDraft = () =>
    withLoading('ai-draft', async () => {
      const values = await aiForm.validateFields()
      const res = await etlApi.draftFromAi({
        message: values.message,
        name: values.name || form.getFieldValue('name') || 'AI 数据清洗',
        datasetIds: values.datasetIds,
        flowId: flowId ?? undefined,
      })
      if (res.warnings?.length) {
        message.warning(res.warnings.join('；'))
      }
      if (res.clarifyHint) {
        message.info(res.clarifyHint)
      }
      if (res.draftGraph) {
        applyDraftToCanvas(res.draftGraph)
      } else if (res.flow.id) {
        const detail = await etlApi.getFlow(res.flow.id)
        applyFlowDetailToCanvas(detail, form, setNodeConfigs, setNodes, setEdges, setFlowStatus)
        if (!isNew && flowId !== res.flow.id) {
          navigate(`/etl/flows/${res.flow.id}`, { replace: true })
        }
      }
      setAiOpen(false)
    })

  const onChatSend = () =>
    withLoading('ai-chat', async () => {
      if (!flowId || !chatInput.trim()) return
      const res = await etlApi.chatFlow(flowId, chatInput.trim())
      setChatInput('')
      setChatMessages(await etlApi.listFlowChatMessages(flowId))
      if (res.draftGraph) {
        setPendingDraft(res.draftGraph)
        message.success('AI 已生成改图建议，可点击「应用 AI 建议」')
      }
    })

  const onPreviewSelected = () =>
    withLoading('preview-node', async () => {
      if (!flowId || !selectedKey) return
      const res = await etlApi.previewNode(flowId, selectedKey)
      setPreviewResult(res)
      setPreviewOpen(true)
    })

  const onSubmitApproval = () =>
    withLoading('submit', async () => {
      if (!flowId) return
      await etlApi.submitFlow(flowId)
      setFlowStatus('PENDING_APPROVAL')
      message.success('已提交审批')
    })

  const onRunFull = () =>
    withLoading('run', async () => {
      if (!flowId) return
      const job = await etlApi.runFlow(flowId)
      message.success(`作业 #${job.id}：${job.status}`)
    })

  const onMigrateIo = () =>
    withLoading('migrate', async () => {
      if (!flowId) return
      const detail = await etlApi.migrateIo(flowId)
      applyFlowDetailToCanvas(detail, form, setNodeConfigs, setNodes, setEdges, setFlowStatus)
      setLegacyIo(false)
      message.success('已升级为输入/输出节点模型')
    })

  const previewNode = previewResult?.chain?.slice(-1)[0]
  const statusColor =
    flowStatus === 'APPROVED' ? 'green' : flowStatus === 'PENDING_APPROVAL' ? 'gold' : 'default'

  const title = isNew ? '新建数据清洗 DAG' : `数据清洗画布 · 流程 #${flowId ?? routeId ?? ''}`

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 12, minHeight: 'calc(100vh - 140px)' }}>
      <Space wrap style={{ justifyContent: 'space-between', width: '100%' }} align="start">
        <Space direction="vertical" size={4}>
          <Typography.Title level={4} style={{ margin: 0 }}>
            {title}
          </Typography.Title>
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            专用于分层清洗 DAG（Prompt → 节点执行 → 数仓表/数据集）。智能问数全过程请在「慧数助手」Workflow 中完成。
          </Typography.Text>
        </Space>
        <Space wrap>
          {!isNew && flowStatus ? <Tag color={statusColor}>{flowStatus}</Tag> : null}
          <Button icon={<RobotOutlined />} onClick={() => setAiOpen(true)}>
            AI 助手
          </Button>
          <Button type="primary" icon={<SaveOutlined />} loading={isLoading('save')} onClick={onSave}>
            保存流程
          </Button>
          {!isNew && flowId != null ? (
            <>
              <Button
                disabled={!can('etl:submit')}
                loading={isLoading('submit')}
                onClick={() => void onSubmitApproval()}
              >
                提交审批
              </Button>
              <Button
                type="primary"
                ghost
                icon={<PlayCircleOutlined />}
                disabled={!can('etl:run_full') || flowStatus !== 'APPROVED'}
                loading={isLoading('run')}
                onClick={() => void onRunFull()}
              >
                全量运行
              </Button>
              <Button
                icon={<EyeOutlined />}
                disabled={!selectedKey}
                loading={isLoading('preview-node')}
                onClick={() => void onPreviewSelected()}
              >
                预览到此节点
              </Button>
              <Link to={`/etl/flows/${flowId}/table`}>
                <Button icon={<TableOutlined />}>表格视图</Button>
              </Link>
            </>
          ) : null}
          <Button onClick={() => navigate('/etl/flows')}>返回列表</Button>
        </Space>
      </Space>

      {!isNew && legacyIo ? (
        <Alert
          type="warning"
          showIcon
          message="旧版流程图（无输入/输出节点）"
          action={
            <Button size="small" loading={isLoading('migrate')} onClick={() => void onMigrateIo()}>
              一键升级
            </Button>
          }
          description="提交审批前需要至少一个「数据输入」与一个「输出登记」节点，可点此自动迁移。"
        />
      ) : null}

      <Card size="small" loading={loading}>
        <Form form={form} layout="inline" style={{ flexWrap: 'wrap', gap: 8 }}>
          <Form.Item name="id" hidden><Input /></Form.Item>
          <Form.Item name="name" label="流程名称" rules={[{ required: true }]}>
            <Input style={{ width: 200 }} placeholder="名称" />
          </Form.Item>
          <Form.Item name="outputDatasetId" label="输出数据集">
            <Select
              allowClear
              showSearch
              optionFilterProp="label"
              style={{ width: 260 }}
              options={datasetOptions}
            />
          </Form.Item>
          <Form.Item name="description" label="描述">
            <Input style={{ width: 280 }} placeholder="可选" />
          </Form.Item>
        </Form>
      </Card>

      <Card style={{ flex: 1 }} styles={{ body: { padding: 0, height: 'min(72vh, 720px)' } }}>
        <ReactFlowProvider>
        <ReactFlow
          nodes={nodes}
          edges={edges}
          nodeTypes={etlFlowNodeTypes}
          onNodesChange={onNodesChange}
          onEdgesChange={onEdgesChange}
          onConnect={onConnect}
          onNodeClick={(_, n) => setSelectedKey(n.id)}
          onPaneClick={() => setSelectedKey(null)}
          deleteKeyCode={['Backspace', 'Delete']}
          onNodesDelete={(deleted) => {
            deleted.forEach((n) => {
              setNodeConfigs((prev) => {
                const next = { ...prev }
                delete next[n.id]
                return next
              })
            })
            if (selectedKey && deleted.some((n) => n.id === selectedKey)) {
              setSelectedKey(null)
            }
          }}
        >
          <Background gap={16} />
          <Controls />
          <MiniMap zoomable pannable />
          <Panel position="top-left">
            <Card
              size="small"
              title="添加节点"
              style={{ width: 220, maxHeight: 'min(72vh, 640px)' }}
              styles={{ body: { paddingTop: 8, paddingBottom: 8 } }}
            >
              <div
                style={{
                  maxHeight: 'min(52vh, 460px)',
                  overflowY: 'auto',
                  overflowX: 'hidden',
                  paddingRight: 4,
                  marginBottom: 8,
                }}
              >
                <Space direction="vertical" style={{ width: '100%' }} size={12}>
                  {ETL_NODE_GROUPS.map((g) => (
                    <div key={g.key}>
                      <Typography.Text type="secondary" style={{ fontSize: 11 }}>
                        {g.title}
                      </Typography.Text>
                      <Space direction="vertical" style={{ width: '100%', marginTop: 4 }} size={6}>
                        {ETL_NODE_TYPES.filter((m) => g.types.includes(m.value)).map((meta) => (
                          <Button
                            key={meta.value}
                            htmlType="button"
                            block
                            size="small"
                            icon={<AppstoreAddOutlined />}
                            onClick={(e) => {
                              e.preventDefault()
                              e.stopPropagation()
                              addNode(meta.value)
                            }}
                            style={{ borderColor: meta.color, color: meta.color, height: 'auto', padding: '6px 8px' }}
                          >
                            <div style={{ textAlign: 'left', width: '100%' }}>
                              <div style={{ fontWeight: 600 }}>{meta.label}</div>
                              <div style={{ fontSize: 10, fontWeight: 400, opacity: 0.85, whiteSpace: 'normal', lineHeight: 1.3 }}>
                                {meta.description}
                              </div>
                            </div>
                          </Button>
                        ))}
                      </Space>
                    </div>
                  ))}
                </Space>
              </div>
              <Typography.Paragraph type="secondary" style={{ fontSize: 11, marginBottom: 0, marginTop: 0 }}>
                新节点出现在本卡片右侧；可拖动画布查看。连线：下圆点→上圆点。Delete 删除选中节点。
              </Typography.Paragraph>
            </Card>
          </Panel>
        </ReactFlow>
        </ReactFlowProvider>
      </Card>

      <Drawer
        title={selectedKey ? `节点 · ${selectedKey}` : '节点属性'}
        open={!!selectedKey}
        onClose={() => setSelectedKey(null)}
        width={400}
        extra={
          <Button danger icon={<DeleteOutlined />} size="small" onClick={removeSelectedNode}>
            删除节点
          </Button>
        }
      >
        {selectedKey && (
          <Form form={nodeForm} layout="vertical">
            <Form.Item name="nodeKey" label="节点 Key">
              <Input disabled />
            </Form.Item>
            <Form.Item name="nodeName" label="名称" rules={[{ required: true }]}>
              <Input />
            </Form.Item>
            <Form.Item
              name="nodeType"
              label="节点类型"
              rules={[{ required: true }]}
              extra={etlNodeMeta(watchedNodeType ?? selectedConfig?.nodeType).description}
            >
              <Select options={etlNodeSelectOptions()} />
            </Form.Item>
            {(watchedNodeType ?? selectedConfig?.nodeType) === 'OUTPUT' ? (
              <>
                <Form.Item name="targetLayer" label="目标层" rules={[{ required: true }]}>
                  <Select allowClear options={['ODS', 'DWD', 'DWS', 'DIM', 'ADS'].map((v) => ({ value: v, label: v }))} />
                </Form.Item>
                <Form.Item name="outputDatasetCode" label="输出数据集编码" rules={[{ required: true }]}>
                  <Input placeholder="小写英文 code，如 order_dwd" />
                </Form.Item>
              </>
            ) : null}
            {(watchedNodeType ?? selectedConfig?.nodeType) === 'INPUT' ? (
              <Form.Item label="输入数据集" required>
                <Select
                  mode="multiple"
                  allowClear
                  placeholder="选择项目数据集"
                  optionFilterProp="label"
                  options={datasetOptions}
                  value={parseDatasetRefs(selectedConfig?.inputDatasetRefs)}
                  onChange={(ids) =>
                    syncNodeVisual(selectedKey, { inputDatasetRefs: JSON.stringify(ids) })
                  }
                />
              </Form.Item>
            ) : null}
            {(watchedNodeType ?? selectedConfig?.nodeType) !== 'INPUT' &&
            (watchedNodeType ?? selectedConfig?.nodeType) !== 'OUTPUT' ? (
              <Form.Item name="prompt" label="业务说明（可选）">
                <Input.TextArea
                  rows={4}
                  placeholder={
                    etlNodeMeta(watchedNodeType ?? selectedConfig?.nodeType).promptPlaceholder ??
                    '补充筛选条件、字段名、聚合口径等'
                  }
                />
              </Form.Item>
            ) : null}
            <Button type="primary" htmlType="button" block onClick={() => void onNodeFormSave()}>
              应用到节点
            </Button>
            {!isNew && flowId && selectedKey ? (
              <Button block icon={<EyeOutlined />} onClick={() => void onPreviewSelected()}>
                预览到此节点
              </Button>
            ) : null}
          </Form>
        )}
      </Drawer>

      <Drawer
        title="AI 规划与对话"
        open={aiOpen}
        onClose={() => setAiOpen(false)}
        width={420}
        extra={
          pendingDraft ? (
            <Button type="primary" size="small" onClick={() => applyDraftToCanvas(pendingDraft)}>
              应用 AI 建议
            </Button>
          ) : null
        }
      >
        <Tabs
          activeKey={aiTab}
          onChange={(k) => setAiTab(k as 'generate' | 'chat')}
          items={[
            {
              key: 'generate',
              label: '生成',
              children: (
                <Form form={aiForm} layout="vertical">
                  <Form.Item name="name" label="流程名称">
                    <Input placeholder="可选" />
                  </Form.Item>
                  <Form.Item name="datasetIds" label="输入数据集">
                    <Select
                      mode="multiple"
                      allowClear
                      placeholder="不选则根据规划器推断"
                      options={datasetOptions}
                    />
                  </Form.Item>
                  <Form.Item name="message" label="清洗目标" rules={[{ required: true }]}>
                    <Input.TextArea rows={5} placeholder="描述指标、过滤条件、分层目标等" />
                  </Form.Item>
                  <Button type="primary" block loading={isLoading('ai-draft')} onClick={() => void onAiDraft()}>
                    生成并加载到画布
                  </Button>
                </Form>
              ),
            },
            {
              key: 'chat',
              label: '对话',
              disabled: isNew || !flowId,
              children: (
                <Space direction="vertical" style={{ width: '100%' }} size={12}>
                  <div style={{ maxHeight: 320, overflow: 'auto', border: '1px solid #f0f0f0', padding: 8, borderRadius: 8 }}>
                    {chatMessages.length === 0 ? (
                      <Typography.Text type="secondary">暂无消息，保存流程后可多轮改图</Typography.Text>
                    ) : (
                      chatMessages.map((m) => (
                        <div key={m.id} style={{ marginBottom: 8 }}>
                          <Typography.Text strong>{m.role === 'user' ? '你' : 'AI'}：</Typography.Text>
                          <Typography.Paragraph style={{ marginBottom: 0, whiteSpace: 'pre-wrap' }}>
                            {m.content}
                          </Typography.Paragraph>
                        </div>
                      ))
                    )}
                  </div>
                  <Input.TextArea
                    rows={3}
                    value={chatInput}
                    onChange={(e) => setChatInput(e.target.value)}
                    placeholder="例如：在 DWD 后增加去重节点"
                  />
                  <Button icon={<SendOutlined />} type="primary" block loading={isLoading('ai-chat')} onClick={() => void onChatSend()}>
                    发送
                  </Button>
                </Space>
              ),
            },
          ]}
        />
      </Drawer>

      <Drawer
        title={previewNode ? `预览 · ${previewNode.nodeKey}` : '节点预览'}
        open={previewOpen}
        onClose={() => setPreviewOpen(false)}
        width={720}
      >
        {previewNode ? (
          <QueryPreviewTable
            data={{
              columns: previewNode.columns.map((name) => ({ name })),
              rows: previewNode.sample,
            }}
            maxRows={1000}
          />
        ) : (
          <Typography.Text type="secondary">无预览数据</Typography.Text>
        )}
      </Drawer>
    </div>
  )
}