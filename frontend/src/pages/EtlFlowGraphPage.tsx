import '@xyflow/react/dist/style.css'
import {
  AppstoreAddOutlined,
  DeleteOutlined,
  EyeOutlined,
  PlayCircleOutlined,
  ReloadOutlined,
  RobotOutlined,
  SaveOutlined,
  SendOutlined,
  TableOutlined,
} from '@ant-design/icons'
import {
  Alert,
  Button,
  Card,
  Divider,
  Drawer,
  Flex,
  Form,
  Input,
  Select,
  Space,
  Spin,
  Tabs,
  Tag,
  Tooltip,
  Typography,
  message,
} from 'antd'
import { useCallback, useEffect, useMemo, useRef, useState, type Dispatch, type SetStateAction } from 'react'
import { Link, useLocation, useNavigate, useParams, useSearchParams } from 'react-router-dom'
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
import { etlJobProgressHint, etlJobProgressInline } from '../components/etl/etlJobProgress'
import EtlNodeConfigPanel from '../components/etl/EtlNodeConfigPanel'
import EtlNodeSchemaLineagePanel from '../components/etl/EtlNodeSchemaLineagePanel'
import {
  defaultNodeConfig,
  parseNodeConfigJson,
  stringifyNodeConfig,
  supportsStructuredConfig,
} from '../components/etl/etlNodeConfig'
import { ETL_NODE_GROUPS, ETL_NODE_TYPES, etlNodeMeta, etlNodeSelectOptions } from '../components/etl/etlNodeMeta'
import EtlPreviewRunChain from '../components/EtlPreviewRunChain'
import QueryPreviewTable from '../components/QueryPreviewTable'
import type { EtlNodeTypeCode } from '../components/etl/etlNodeMeta'
import { datasetApi, etlApi, projectApi } from '../api'
import {
  etlFlowCanSubmit,
  etlFlowStatusLabel,
  etlFlowStatusTagColor,
  type ConversationMessage,
  type DsDataset,
  type EtlFlowNode,
  type FlowDetailResponse,
  type FlowEdgeRequest,
  type FlowNodeRequest,
  type EtlJobRun,
  type EtlFlowSchemaLineageResponse,
  type FlowSaveRequest,
  type PreviewResult,
} from '../api/types'
import { useAsyncAction } from '../hooks/useAsyncAction'
import { useCapabilities } from '../hooks/useCapabilities'
import { pollJobUntilFinished } from '../utils/etlJobPoll'
import { formatDateTime } from '../utils/formatDateTime'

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

function inputDatasetIdsFromFlow(nodes: EtlFlowNode[]): number[] {
  const ids = new Set<number>()
  for (const n of nodes) {
    if (n.nodeType === 'INPUT') {
      for (const id of parseDatasetRefs(n.inputDatasetRefs)) {
        ids.add(id)
      }
    }
  }
  return [...ids]
}

function syncAiPlanningForm(
  aiForm: { setFieldsValue: (v: Record<string, unknown>) => void },
  flow: FlowDetailResponse,
  nameFallback?: string,
) {
  aiForm.setFieldsValue({
    name: flow.name ?? nameFallback ?? '',
    message: flow.lastPlanningMessage ?? '',
    datasetIds: inputDatasetIdsFromFlow(flow.nodes ?? []),
  })
}

function applyFlowDetailToCanvas(
  flow: FlowDetailResponse,
  form: { setFieldsValue: (v: Partial<FlowSaveRequest>) => void },
  setNodeConfigs: Dispatch<SetStateAction<Record<string, FlowNodeRequest>>>,
  setNodes: Dispatch<SetStateAction<Node<EtlCanvasNodeData>[]>>,
  setEdges: Dispatch<SetStateAction<Edge[]>>,
  setFlowStatus: (s: string | undefined) => void,
  setFlowTimestamps: (t: { createdAt?: string; updatedAt?: string }) => void,
) {
  form.setFieldsValue({
    id: flow.id,
    name: flow.name,
    description: flow.description,
    outputDatasetId: flow.outputDatasetId,
  })
  setFlowStatus(flow.status)
  setFlowTimestamps({ createdAt: flow.createdAt, updatedAt: flow.updatedAt })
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
      nodeConfigJson: n.nodeConfigJson,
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
  const [searchParams] = useSearchParams()
  const focusNodeFromUrl = searchParams.get('focusNode')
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
  const [flowTimestamps, setFlowTimestamps] = useState<{ createdAt?: string; updatedAt?: string }>({})
  const [aiOpen, setAiOpen] = useState(false)
  const [aiTab, setAiTab] = useState<'generate' | 'chat'>('generate')
  const [aiForm] = Form.useForm<{ name?: string; message: string; datasetIds?: number[] }>()
  const [chatInput, setChatInput] = useState('')
  const [chatMessages, setChatMessages] = useState<ConversationMessage[]>([])
  const [pendingDraft, setPendingDraft] = useState<FlowSaveRequest | null>(null)
  const [previewOpen, setPreviewOpen] = useState(false)
  const [previewResult, setPreviewResult] = useState<PreviewResult | null>(null)
  const [schemaLineage, setSchemaLineage] = useState<EtlFlowSchemaLineageResponse | null>(null)
  const [schemaLineageLoading, setSchemaLineageLoading] = useState(false)
  const schemaLineageTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null)
  const [legacyIo, setLegacyIo] = useState(false)
  const [latestFullJob, setLatestFullJob] = useState<EtlJobRun | null>(null)
  const [etlAutoApprove, setEtlAutoApprove] = useState(false)

  const selectedConfig = selectedKey ? nodeConfigs[selectedKey] : undefined
  const canRunFull =
    flowStatus === 'APPROVED' || (etlAutoApprove && flowStatus !== 'PENDING_APPROVAL')
  const aiBusy = isLoading('ai-regen-flow') || isLoading('ai-draft')

  const refreshLatestFullJob = useCallback(async () => {
    if (flowId == null) {
      setLatestFullJob(null)
      return
    }
    const jobs = await etlApi.listJobs({ flowId, page: 1, size: 20 })
    const full = jobs.find((j) => j.runMode === 'FULL')
    setLatestFullJob(full ?? null)
  }, [flowId])

  const upstreamForSelected = useMemo(() => {
    if (!selectedKey) return []
    return edges
      .filter((e) => e.target === selectedKey)
      .map((e) => {
        const key = String(e.source)
        return {
          key,
          label: nodeConfigs[key]?.nodeName?.trim() || key,
        }
      })
  }, [selectedKey, edges, nodeConfigs])

  const buildSchemaLineagePayload = useCallback((): FlowSaveRequest => {
    const base = form.getFieldsValue()
    const nodePayload: FlowNodeRequest[] = nodes.map((n) => {
      const cfg = nodeConfigs[n.id]
      return {
        ...cfg,
        nodeKey: n.id,
        positionX: Math.round(n.position.x),
        positionY: Math.round(n.position.y),
      }
    })
    const edgePayload = edges.map((e) => ({
      fromNodeKey: String(e.source),
      toNodeKey: String(e.target),
    }))
    return {
      ...base,
      id: isNew ? undefined : flowId ?? undefined,
      nodes: nodePayload,
      edges: edgePayload,
    }
  }, [nodes, edges, nodeConfigs, form, flowId, isNew])

  useEffect(() => {
    if (nodes.length === 0) {
      setSchemaLineage(null)
      return
    }
    setSchemaLineageLoading(true)
    if (schemaLineageTimerRef.current) {
      clearTimeout(schemaLineageTimerRef.current)
    }
    schemaLineageTimerRef.current = setTimeout(() => {
      void etlApi
        .schemaLineage(buildSchemaLineagePayload())
        .then((res) => setSchemaLineage(res))
        .catch(() => setSchemaLineage(null))
        .finally(() => setSchemaLineageLoading(false))
    }, 400)
    return () => {
      if (schemaLineageTimerRef.current) {
        clearTimeout(schemaLineageTimerRef.current)
      }
    }
  }, [nodes, edges, nodeConfigs, buildSchemaLineagePayload])

  const selectedSchemaLineage = useMemo(() => {
    if (!selectedKey || !schemaLineage?.nodes) return null
    return schemaLineage.nodes.find((n) => n.nodeKey === selectedKey) ?? null
  }, [selectedKey, schemaLineage])

  /** 避免 addNode 等本地改动画布时因 effect 依赖变化再次 getFlow 覆盖编辑 */
  const loadedFlowKeyRef = useRef<string | null>(null)

  useEffect(() => {
    datasetApi.listWarehouse().then(setDatasets)
    projectApi.current().then((p) => setEtlAutoApprove(Boolean(p.etlAutoApprove))).catch(() => setEtlAutoApprove(false))
  }, [])

  useEffect(() => {
    void refreshLatestFullJob()
  }, [refreshLatestFullJob])

  useEffect(() => {
    const running =
      latestFullJob?.status === 'RUNNING' || latestFullJob?.status === 'PENDING'
    if (!running) return
    const timer = window.setInterval(() => void refreshLatestFullJob(), 4000)
    return () => window.clearInterval(timer)
  }, [latestFullJob?.status, latestFullJob?.id, refreshLatestFullJob])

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
        applyFlowDetailToCanvas(flow, form, setNodeConfigs, setNodes, setEdges, setFlowStatus, setFlowTimestamps)
        syncAiPlanningForm(aiForm, flow)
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
    if (flowId == null || !aiOpen || aiTab !== 'generate') {
      return
    }
    void etlApi
      .getFlow(flowId)
      .then((flow) => syncAiPlanningForm(aiForm, flow, form.getFieldValue('name')))
      .catch(() => undefined)
  }, [flowId, aiOpen, aiTab, aiForm, form])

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

  useEffect(() => {
    if (!focusNodeFromUrl || loading) return
    if (!nodeConfigs[focusNodeFromUrl]) return
    setSelectedKey(focusNodeFromUrl)
    focusCanvasNode(focusNodeFromUrl)
  }, [focusNodeFromUrl, loading, nodeConfigs, focusCanvasNode])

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
      nodeConfigJson: supportsStructuredConfig(nodeType)
        ? stringifyNodeConfig(defaultNodeConfig(nodeType))
        : undefined,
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
      const aiValues = aiForm.getFieldsValue()
      const payload: FlowSaveRequest = {
        ...base,
        id: isNew ? undefined : flowId ?? undefined,
        nodes: nodePayload,
        edges: edgePayload,
        lastPlanningMessage: aiValues.message?.trim() || undefined,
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
    applyFlowDetailToCanvas(detail, form, setNodeConfigs, setNodes, setEdges, setFlowStatus, setFlowTimestamps)
    loadedFlowKeyRef.current = null
    setLegacyIo(false)
    setPendingDraft(null)
    message.info('已应用 AI 建议到画布，请点击「保存流程」写入服务器')
  }

  const onRegenerateFlow = () =>
    withLoading('ai-regen-flow', async () => {
      if (!flowId) return
      let values: { message?: string }
      try {
        values = await aiForm.validateFields(['message'])
      } catch {
        message.warning('请先填写清洗目标')
        return
      }
      try {
        const res = await etlApi.regenerateFlow(flowId, values.message)
        if (res.warnings?.length) {
          message.warning(res.warnings.join('；'), 8)
        }
        const detail = await etlApi.getFlow(flowId)
        applyFlowDetailToCanvas(detail, form, setNodeConfigs, setNodes, setEdges, setFlowStatus, setFlowTimestamps)
        syncAiPlanningForm(aiForm, detail)
        loadedFlowKeyRef.current = String(flowId)
        setFlowStatus(detail.status ?? 'DRAFT')
        message.success('流程已全量重新生成，请核对各节点表单后保存/运行')
      } catch (e) {
        message.error(e instanceof Error ? e.message : '重新生成失败')
        throw e
      }
    })

  const onRegenerateNode = () =>
    withLoading('ai-regen-node', async () => {
      if (!flowId || !selectedKey) return
      const t = watchedNodeType ?? selectedConfig?.nodeType
      if (t === 'INPUT' || t === 'OUTPUT') {
        message.warning('仅加工节点支持 AI 重新生成')
        return
      }
      const hint = nodeForm.getFieldValue('prompt') as string | undefined
      const res = await etlApi.regenerateNode(flowId, selectedKey, hint)
      if (res.warnings?.length) message.warning(res.warnings.join('；'))
      if (res.draftGraph) {
        applyDraftToCanvas(res.draftGraph)
        message.success('已应用 AI 节点配置到画布，请点击「保存流程」')
      }
    })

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
        applyFlowDetailToCanvas(detail, form, setNodeConfigs, setNodes, setEdges, setFlowStatus, setFlowTimestamps)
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
      const hit = res.chain?.find((n) => n.nodeKey === selectedKey)
      if (hit?.status === 'FAILED') {
        message.error(hit.errorLog?.split('\n')[0] || res.jobErrorMsg || '节点上次运行失败')
      } else if (hit?.status === 'NO_DATA') {
        message.info('数仓暂无该节点数据，可点击「重跑」生成')
      }
      setPreviewResult(res)
      setPreviewOpen(true)
    })

  const onRerunSelected = () =>
    withLoading('rerun-node', async () => {
      if (!flowId || !selectedKey) return
      const cfg = nodeConfigs[selectedKey]
      if (cfg?.nodeType === 'INPUT' && parseDatasetRefs(cfg.inputDatasetRefs).length === 0) {
        message.warning('请先在输入节点绑定数据集并保存流程，再重跑')
        return
      }
      const job = await etlApi.rerunNode(flowId, selectedKey)
      const runId = job.id
      if (!runId) {
        message.error('未返回作业 ID')
        return
      }
      message.loading({ content: `重跑作业 #${runId} 进行中…`, key: 'rerun', duration: 0 })
      try {
        const detail = await pollJobUntilFinished(runId)
        const ok = detail.jobRun.status === 'SUCCESS'
        message.destroy('rerun')
        if (ok) {
          message.success(`重跑成功（作业 #${runId}）`)
        } else {
          message.error(detail.jobRun.errorMsg || `重跑失败（作业 #${runId}）`)
        }
        const res = await etlApi.previewNode(flowId, selectedKey)
        setPreviewResult(res)
        setPreviewOpen(true)
      } catch (e) {
        message.destroy('rerun')
        message.error(e instanceof Error ? e.message : '重跑失败')
      }
    })

  const onSubmitApproval = () =>
    withLoading('submit', async () => {
      if (!flowId) return
      if (!etlFlowCanSubmit(flowStatus)) {
        if (flowStatus === 'PENDING_APPROVAL') {
          message.info('流程已在审批中，请到治理审批处理')
        } else if (flowStatus === 'APPROVED') {
          message.info('流程已审批通过')
        }
        return
      }
      const flow = await etlApi.submitFlow(flowId)
      setFlowStatus(flow.status ?? 'PENDING_APPROVAL')
      message.success(etlAutoApprove ? '本项目免治理审批，流程已标记为可运行' : '已提交审批')
    })

  const onRunFull = () =>
    withLoading('run', async () => {
      if (!flowId) return
      const job = await etlApi.runFlow(flowId)
      const runId = job.id
      if (!runId) {
        message.error('未返回作业 ID')
        return
      }
      setLatestFullJob(job)
      message.success(`已提交全量作业 #${runId}，后台执行中；本页将自动刷新状态，也可打开 ETL 作业查看节点进度`)
    })

  const onMigrateIo = () =>
    withLoading('migrate', async () => {
      if (!flowId) return
      const detail = await etlApi.migrateIo(flowId)
      applyFlowDetailToCanvas(detail, form, setNodeConfigs, setNodes, setEdges, setFlowStatus, setFlowTimestamps)
      setLegacyIo(false)
      message.success('已升级为输入/输出节点模型')
    })

  const previewNode =
    previewResult?.chain?.find((n) => n.nodeKey === selectedKey) ?? previewResult?.chain?.slice(-1)[0]
  const statusColor = etlFlowStatusTagColor(flowStatus)

  const title = isNew ? '新建数据清洗 DAG' : `数据清洗画布 · 流程 #${flowId ?? routeId ?? ''}`

  return (
    <div
      style={{
        display: 'flex',
        flexDirection: 'column',
        gap: 12,
        minHeight: 'calc(100vh - 56px)',
        padding: '16px 24px 24px',
        boxSizing: 'border-box',
        position: 'relative',
      }}
    >
      {aiBusy ? (
        <div
          style={{
            position: 'fixed',
            inset: 0,
            zIndex: 2000,
            background: 'rgba(255,255,255,0.72)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            pointerEvents: 'all',
          }}
        >
          <Space direction="vertical" align="center" size="middle">
            <Spin size="large" />
            <Typography.Text strong>
              {isLoading('ai-regen-flow') ? 'AI 正在全量重新生成流程…' : 'AI 正在生成流程…'}
            </Typography.Text>
            <Typography.Text type="secondary" style={{ fontSize: 12 }}>
              通常需要 1–3 分钟，完成前请勿关闭页面或重复点击
            </Typography.Text>
          </Space>
        </div>
      ) : null}
      <Space wrap style={{ justifyContent: 'space-between', width: '100%' }} align="start">
        <Space direction="vertical" size={4}>
          <Typography.Title level={4} style={{ margin: 0 }}>
            {title}
          </Typography.Title>
          {!isNew && (flowTimestamps.createdAt || flowTimestamps.updatedAt) ? (
            <Typography.Text type="secondary" style={{ fontSize: 11 }}>
              创建 {formatDateTime(flowTimestamps.createdAt)}
              {flowTimestamps.updatedAt ? ` · 更新 ${formatDateTime(flowTimestamps.updatedAt)}` : ''}
            </Typography.Text>
          ) : null}
        </Space>
        <Flex wrap="wrap" gap={12} align="center" justify="flex-end">
          {!isNew && flowStatus ? (
            <Tag color={statusColor}>{etlFlowStatusLabel(flowStatus)}</Tag>
          ) : null}
          <Flex gap={8} wrap="wrap" align="center">
            <Button icon={<RobotOutlined />} disabled={aiBusy} onClick={() => setAiOpen(true)}>
              AI 助手
            </Button>
            <Button type="primary" icon={<SaveOutlined />} loading={isLoading('save')} disabled={aiBusy} onClick={onSave}>
              保存流程
            </Button>
          </Flex>
          {!isNew && flowId != null ? (
            <>
              <Divider type="vertical" style={{ height: 22, margin: 0, borderColor: '#e8e8e8' }} />
              <Flex gap={8} wrap="wrap" align="center">
                {etlFlowCanSubmit(flowStatus) && !etlAutoApprove ? (
                  <Button
                    disabled={!can('etl:submit')}
                    loading={isLoading('submit')}
                    onClick={() => void onSubmitApproval()}
                  >
                    提交审批
                  </Button>
                ) : etlFlowCanSubmit(flowStatus) && etlAutoApprove ? (
                  <Button
                    disabled={!can('etl:submit')}
                    loading={isLoading('submit')}
                    onClick={() => void onSubmitApproval()}
                  >
                    确认可运行
                  </Button>
                ) : flowStatus === 'PENDING_APPROVAL' ? (
                  <Link to="/governance/approvals">
                    <Button type="default">待审批 · 去治理</Button>
                  </Link>
                ) : null}
                <Button
                  type="primary"
                  icon={<PlayCircleOutlined />}
                  disabled={!can('etl:run_full') || !canRunFull}
                  loading={isLoading('run')}
                  onClick={() => void onRunFull()}
                >
                  全量运行
                </Button>
                <Button
                  icon={<ReloadOutlined />}
                  loading={isLoading('refresh-full')}
                  onClick={() =>
                    void withLoading('refresh-full', async () => {
                      await refreshLatestFullJob()
                      message.success('已刷新全量作业状态')
                    })
                  }
                >
                  刷新全量状态
                </Button>
                <Link to={`/etl/flows/${flowId}/table`}>
                  <Button icon={<TableOutlined />}>表格视图</Button>
                </Link>
                <Link to="/etl/jobs">
                  <Button>ETL 作业</Button>
                </Link>
              </Flex>
            </>
          ) : null}
          <Divider type="vertical" style={{ height: 22, margin: 0, borderColor: '#e8e8e8' }} />
          <Button onClick={() => navigate('/etl/flows')}>返回列表</Button>
        </Flex>
      </Space>

      {!isNew && latestFullJob?.id ? (
        <Flex align="center" gap={8} wrap style={{ fontSize: 12, lineHeight: 1.4 }}>
          <Tag
            color={
              latestFullJob.status === 'FAILED'
                ? 'error'
                : latestFullJob.status === 'SUCCESS'
                  ? 'success'
                  : 'processing'
            }
          >
            全量 #{latestFullJob.id} {latestFullJob.status ?? '—'}
            {etlJobProgressInline(latestFullJob) ?? ''}
          </Tag>
          {latestFullJob.status === 'FAILED' && etlJobProgressHint(latestFullJob) ? (
            <Typography.Text type="danger" ellipsis style={{ maxWidth: 420 }} title={etlJobProgressHint(latestFullJob)}>
              {etlJobProgressHint(latestFullJob)?.split('\n')[0]}
            </Typography.Text>
          ) : null}
          <Link to="/etl/jobs">作业</Link>
        </Flex>
      ) : null}

      {!isNew && legacyIo ? (
        <Flex align="center" gap={8} wrap style={{ fontSize: 12 }}>
          <Tag color="warning">旧版图</Tag>
          <Button size="small" loading={isLoading('migrate')} onClick={() => void onMigrateIo()}>
            升级输入/输出
          </Button>
        </Flex>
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
          nodesDraggable={!aiBusy}
          nodesConnectable={!aiBusy}
          elementsSelectable={!aiBusy}
          onEdgesChange={onEdgesChange}
          onConnect={aiBusy ? undefined : onConnect}
          onNodeClick={aiBusy ? undefined : (_, n) => setSelectedKey(n.id)}
          onPaneClick={aiBusy ? undefined : () => setSelectedKey(null)}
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
                          <button
                            key={meta.value}
                            type="button"
                            onClick={(e) => {
                              e.preventDefault()
                              e.stopPropagation()
                              addNode(meta.value)
                            }}
                            style={{
                              display: 'flex',
                              alignItems: 'flex-start',
                              gap: 8,
                              width: '100%',
                              margin: 0,
                              padding: '8px 10px',
                              textAlign: 'left',
                              cursor: 'pointer',
                              border: '1px solid #f0f0f0',
                              borderRadius: 8,
                              background: '#fafafa',
                              boxShadow: '0 1px 2px rgba(0,0,0,0.04)',
                            }}
                          >
                            <span
                              style={{
                                width: 3,
                                alignSelf: 'stretch',
                                borderRadius: 2,
                                background: meta.color,
                                flexShrink: 0,
                              }}
                            />
                            <span style={{ flex: 1, minWidth: 0, display: 'flex', alignItems: 'center', gap: 6 }}>
                              <AppstoreAddOutlined style={{ color: meta.color, fontSize: 12 }} />
                              <span style={{ fontWeight: 600, fontSize: 12, color: '#262626' }}>{meta.label}</span>
                            </span>
                          </button>
                        ))}
                      </Space>
                    </div>
                  ))}
                </Space>
              </div>
            </Card>
          </Panel>
        </ReactFlow>
        </ReactFlowProvider>
      </Card>

      <Drawer
        title={
          selectedKey ? (
            <Flex vertical gap={2}>
              <Typography.Text strong style={{ fontSize: 16 }}>
                {selectedConfig?.nodeName?.trim() || selectedKey}
              </Typography.Text>
              <Typography.Text type="secondary" style={{ fontSize: 12, fontWeight: 400 }}>
                {selectedKey}
                {selectedConfig?.nodeType ? ` · ${etlNodeMeta(selectedConfig.nodeType).short}` : ''}
              </Typography.Text>
            </Flex>
          ) : (
            '节点属性'
          )
        }
        open={!!selectedKey}
        onClose={() => setSelectedKey(null)}
        width={400}
        styles={{ body: { paddingBottom: 8 } }}
        extra={
          <Tooltip title="从画布移除此节点">
            <Button danger type="text" icon={<DeleteOutlined />} size="small" onClick={removeSelectedNode}>
              删除
            </Button>
          </Tooltip>
        }
        footer={
          selectedKey && !isNew && flowId ? (
            <Flex vertical gap={10} style={{ width: '100%' }}>
              <Button type="primary" block size="large" onClick={() => void onNodeFormSave()}>
                保存节点配置
              </Button>
              <Flex gap={8}>
                  <Tooltip title="直接查询当前节点数仓表，最多 100 行">
                    <Button
                      style={{ flex: 1 }}
                      icon={<EyeOutlined />}
                      loading={isLoading('preview-node')}
                      onClick={() => void onPreviewSelected()}
                    >
                      预览
                    </Button>
                  </Tooltip>
                  <Tooltip title="从输入起重跑至此节点，覆盖 ETL 数仓表">
                    <Button
                      style={{ flex: 1 }}
                      type="default"
                      icon={<ReloadOutlined />}
                      loading={isLoading('rerun-node')}
                      onClick={() => void onRerunSelected()}
                    >
                      重跑
                    </Button>
                  </Tooltip>
                </Flex>
              {selectedConfig?.nodeType &&
              selectedConfig.nodeType !== 'INPUT' &&
              selectedConfig.nodeType !== 'OUTPUT' ? (
                <Button block icon={<RobotOutlined />} loading={isLoading('ai-regen-node')} onClick={() => void onRegenerateNode()}>
                  AI 重新生成此节点
                </Button>
              ) : null}
            </Flex>
          ) : selectedKey ? (
            <Button type="primary" block size="large" onClick={() => void onNodeFormSave()}>
              保存节点配置
            </Button>
          ) : null
        }
      >
        {selectedKey && (
          <Form form={nodeForm} layout="vertical">
            <EtlNodeSchemaLineagePanel
              lineage={selectedSchemaLineage}
              loading={schemaLineageLoading}
              cyclicMessage={schemaLineage?.cyclic ? schemaLineage.message : null}
            />
            <Form.Item name="nodeKey" label="节点 Key">
              <Input disabled />
            </Form.Item>
            <Form.Item name="nodeName" label="名称" rules={[{ required: true }]}>
              <Input />
            </Form.Item>
            <Form.Item name="nodeType" label="节点类型" rules={[{ required: true }]}>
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
            {supportsStructuredConfig(watchedNodeType ?? selectedConfig?.nodeType) && selectedKey ? (
              <EtlNodeConfigPanel
                nodeType={watchedNodeType ?? selectedConfig?.nodeType}
                upstreamNodes={upstreamForSelected}
                value={parseNodeConfigJson(selectedConfig?.nodeConfigJson, watchedNodeType ?? selectedConfig?.nodeType)}
                onChange={(cfg) =>
                  syncNodeVisual(selectedKey, { nodeConfigJson: stringifyNodeConfig(cfg) })
                }
              />
            ) : null}
            {(watchedNodeType ?? selectedConfig?.nodeType) !== 'INPUT' &&
            (watchedNodeType ?? selectedConfig?.nodeType) !== 'OUTPUT' ? (
              <Form.Item name="prompt" label="补充说明（可选）">
                <Input.TextArea
                  rows={3}
                  placeholder={
                    etlNodeMeta(watchedNodeType ?? selectedConfig?.nodeType).promptPlaceholder ??
                    '例如：金额单位为元、排除测试数据等'
                  }
                />
              </Form.Item>
            ) : null}
          </Form>
        )}
      </Drawer>

      <Drawer
        title="AI 规划与对话"
        open={aiOpen}
        onClose={() => (aiBusy ? undefined : setAiOpen(false))}
        maskClosable={!aiBusy}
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
                  <Form.Item
                    name="message"
                    label="清洗目标"
                    tooltip="展示本流程最近一次构图输入，可在此修改后再点「重新生成」"
                    rules={[{ required: true, message: '请填写清洗目标' }]}
                  >
                    <Input.TextArea
                      rows={8}
                      placeholder="加载已有流程后会自动填入上次清洗目标；描述指标、过滤、分层与字段清洗口径"
                    />
                  </Form.Item>
                  <Button type="primary" block loading={isLoading('ai-draft')} onClick={() => void onAiDraft()}>
                    生成并加载到画布
                  </Button>
                  {!isNew && flowId ? (
                    <Button
                      block
                      style={{ marginTop: 8 }}
                      icon={<ReloadOutlined />}
                      disabled={aiBusy}
                      loading={isLoading('ai-regen-flow')}
                      onClick={() => void onRegenerateFlow()}
                    >
                      AI 全量重新生成（替换原流程）
                    </Button>
                  ) : null}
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
        title={
          previewNode
            ? `预览 · ${previewNode.nodeName?.trim() || previewNode.nodeKey}`
            : '节点预览'
        }
        open={previewOpen}
        onClose={() => setPreviewOpen(false)}
        width={720}
      >
        {previewResult ? (
          <EtlPreviewRunChain preview={previewResult} highlightNodeKey={selectedKey} />
        ) : null}
        {previewNode ? (
          previewNode.status === 'FAILED' ? (
            <Alert
              type="error"
              showIcon
              message="本节点未产出数据"
              description={
                <pre style={{ margin: 0, maxHeight: 240, overflow: 'auto', whiteSpace: 'pre-wrap' }}>
                  {previewNode.errorLog || '未知错误'}
                </pre>
              }
            />
          ) : (
            <QueryPreviewTable
              data={{
                columns: previewNode.columns,
                rows: previewNode.sample,
              }}
              maxRows={100}
            />
          )
        ) : (
          <Typography.Text type="secondary">无预览数据</Typography.Text>
        )}
      </Drawer>
    </div>
  )
}