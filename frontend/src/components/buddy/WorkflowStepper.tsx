import { ReloadOutlined, SaveOutlined } from '@ant-design/icons'
import { Button, Form, Input, Space, Steps, Tabs, Typography, message } from 'antd'
import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { conversationApi, etlApi } from '../../api'
import type { WorkflowPlanDraft, WorkflowStep, WorkflowStepStatus, WorkflowTraceNode } from '../../api/types'
import WorkflowGraphView from './WorkflowGraphView'

type Props = {
  sessionKey: string | null
  refreshToken?: number
}

function stepAntStatus(status: WorkflowStepStatus): 'wait' | 'process' | 'finish' | 'error' {
  switch (status) {
    case 'success':
      return 'finish'
    case 'failed':
      return 'error'
    case 'running':
    case 'waiting_user':
      return 'process'
    default:
      return 'wait'
  }
}

function layersToInput(v: WorkflowPlanDraft['buildLayers']): string {
  if (Array.isArray(v)) return v.join(', ')
  if (typeof v === 'string') return v
  return ''
}

function biPlanText(draft: WorkflowPlanDraft) {
  const shape = draft.biChartType === 'pie' ? '饼图' : draft.biChartType === 'line' ? '折线图' : draft.biChartType === 'bar' ? '柱状图' : '图形自动'
  const parts = [shape]
  if (draft.biChartDimension) parts.push(`维度「${draft.biChartDimension}」`)
  if (draft.biChartMeasure) parts.push(`指标「${draft.biChartMeasure}」`)
  return parts.join('，')
}

function workflowActive(steps: WorkflowStep[]): boolean {
  return steps.some((s) => ['running', 'pending', 'waiting_user'].includes(s.status))
}

export default function WorkflowStepper({ sessionKey, refreshToken }: Props) {
  const [steps, setSteps] = useState<WorkflowStep[]>([])
  const [trace, setTrace] = useState<WorkflowTraceNode[]>([])
  const [planDraft, setPlanDraft] = useState<WorkflowPlanDraft>({})
  const [loading, setLoading] = useState(false)
  const [planForm] = Form.useForm<{
    action?: string
    startLayer?: string
    buildLayers?: string
    clarifyHint?: string
  }>()

  const fetchSteps = useCallback(async () => {
    if (!sessionKey) {
      setSteps([])
      setPlanDraft({})
      return
    }
    try {
      const res = await conversationApi.getWorkflowSteps(sessionKey)
      setSteps(res.steps ?? [])
      setTrace(res.trace ?? [])
      const draft = res.planDraft ?? {}
      setPlanDraft(draft)
      if (draft && Object.keys(draft).length > 0) {
        planForm.setFieldsValue({
          action: draft.action,
          startLayer: draft.startLayer,
          buildLayers: layersToInput(draft.buildLayers),
          clarifyHint: draft.clarifyHint,
        })
      }
    } catch {
      /* ignore */
    }
  }, [sessionKey, planForm])

  useEffect(() => {
    void fetchSteps()
  }, [fetchSteps, refreshToken])

  useEffect(() => {
    if (!sessionKey) return
    const ms = steps.length === 0 ? 10000 : workflowActive(steps) ? 4000 : 12000
    const id = window.setInterval(() => void fetchSteps(), ms)
    return () => window.clearInterval(id)
  }, [sessionKey, steps, fetchSteps])

  const showPlanEditor = useMemo(() => {
    if (!Object.keys(planDraft).length) return false
    const planStep = steps.find((s) => s.id === 'plan')
    return planStep != null && planStep.status !== 'skipped' && planStep.status !== 'pending'
  }, [planDraft, steps])

  const savePlan = async () => {
    if (!sessionKey) return
    const values = await planForm.validateFields()
    setLoading(true)
    try {
      const res = await conversationApi.patchWorkflowPlan(sessionKey, {
        action: values.action,
        startLayer: values.startLayer,
        buildLayers: values.buildLayers,
        clarifyHint: values.clarifyHint,
      })
      setPlanDraft(res.planDraft)
      message.success('已保存规划修订')
      await fetchSteps()
    } finally {
      setLoading(false)
    }
  }

  const regenerateFlow = async () => {
    if (!sessionKey) return
    setLoading(true)
    try {
      const res = await conversationApi.regenerateWorkflowFlow(sessionKey)
      message.success(`已重新生成 DAG #${res.flowId ?? ''}`)
      await fetchSteps()
    } finally {
      setLoading(false)
    }
  }

  const rerunFailedNode = async (flowId: number, nodeKey: string) => {
    setLoading(true)
    try {
      await etlApi.rerunNode(flowId, nodeKey)
      message.success('已提交节点重跑')
      await fetchSteps()
    } finally {
      setLoading(false)
    }
  }

  if (!sessionKey) {
    return (
      <Typography.Text type="secondary" style={{ fontSize: 12 }}>
        发送问数消息后，此处显示 Workflow 步骤进度。
      </Typography.Text>
    )
  }

  if (!steps.length && !trace.length) {
    return (
      <Typography.Text type="secondary" style={{ fontSize: 12 }}>
        暂无 Workflow 进度（发送问数后此处会出现业务步骤与可视化追踪）。
      </Typography.Text>
    )
  }

  return (
    <Tabs
      size="small"
      items={[
        {
          key: 'graph',
          label: '可视化',
          children: (
            <Space direction="vertical" size={8} style={{ width: '100%' }}>
              <WorkflowGraphView trace={trace} />
              <Typography.Text type="secondary" style={{ fontSize: 11 }}>
                节点含规划器、Agent、向量/BM25/融合/Rerank、语义 SQL 与图表；颜色表示成功/失败/进行中。
              </Typography.Text>
            </Space>
          ),
        },
        {
          key: 'steps',
          label: '业务步骤',
          children: (
    <Space direction="vertical" size={12} style={{ width: '100%' }}>
      <Steps
        direction="vertical"
        size="small"
        items={steps.map((s) => {
          const meta = s.meta ?? {}
          const flowId = meta.flowId != null ? Number(meta.flowId) : undefined
          const failedNodeKey =
            typeof meta.failedNodeKey === 'string' && meta.failedNodeKey
              ? meta.failedNodeKey
              : undefined
          const skipped = s.status === 'skipped'
          const descParts: ReactNode[] = []
          if (skipped) {
            descParts.push(
              <Typography.Text key="skip" type="secondary" style={{ fontSize: 12 }}>
                已跳过
              </Typography.Text>,
            )
          } else if (s.summary) {
            descParts.push(
              <Typography.Text key="sum" type="secondary" style={{ fontSize: 12 }}>
                {s.summary}
              </Typography.Text>,
            )
          }
          if (s.id === 'analytics_chart') {
            descParts.push(
              <div key="bi">
                <Link to="/bi/charts" style={{ fontSize: 12 }}>
                  打开 BI 报表
                </Link>
              </div>,
            )
          }
          if (flowId && (s.id === 'etl_draft' || s.id === 'approval' || s.id === 'etl_run')) {
            const to =
              s.id === 'etl_run' && failedNodeKey
                ? `/etl/flows/${flowId}?focusNode=${encodeURIComponent(failedNodeKey)}`
                : `/etl/flows/${flowId}`
            descParts.push(
              <div key="link">
                <Link to={to} style={{ fontSize: 12 }}>
                  打开画布 #{flowId}
                  {failedNodeKey ? ` · 定位节点 ${failedNodeKey}` : ''}
                </Link>
              </div>,
            )
          }
          if (s.id === 'etl_run' && s.status === 'failed' && flowId && failedNodeKey) {
            descParts.push(
              <Button
                key="rerun"
                size="small"
                type="link"
                style={{ padding: 0, height: 'auto', fontSize: 12 }}
                loading={loading}
                onClick={() => void rerunFailedNode(flowId, failedNodeKey)}
              >
                重跑失败节点
              </Button>,
            )
          }
          return {
            title: s.title,
            status: skipped ? 'wait' : stepAntStatus(s.status),
            description: descParts.length ? <Space direction="vertical" size={2}>{descParts}</Space> : undefined,
          }
        })}
      />

      {showPlanEditor ? (
        <div>
          <Typography.Text strong style={{ fontSize: 13 }}>
            修订建仓规划
          </Typography.Text>
          <Typography.Paragraph type="secondary" style={{ margin: '6px 0 0', fontSize: 12 }}>
            {planDraft.biChartSpecified
              ? `报表按提示：${biPlanText(planDraft)}`
              : '未指定报表，结果出来后按数据自动匹配'}
          </Typography.Paragraph>
          <Form form={planForm} layout="vertical" size="small" style={{ marginTop: 8 }}>
            <Form.Item name="action" label="动作">
              <Input placeholder="NEED_BUILD / REUSE / …" />
            </Form.Item>
            <Form.Item name="startLayer" label="起点层">
              <Input placeholder="RAW / STG / …" />
            </Form.Item>
            <Form.Item name="buildLayers" label="建仓层（逗号分隔）">
              <Input placeholder="STG, DW, DM" />
            </Form.Item>
            <Form.Item name="clarifyHint" label="澄清说明">
              <Input.TextArea rows={2} placeholder="口径或时间范围补充" />
            </Form.Item>
            <Space wrap>
              <Button size="small" icon={<SaveOutlined />} loading={loading} onClick={() => void savePlan()}>
                保存规划
              </Button>
              <Button size="small" type="primary" icon={<ReloadOutlined />} loading={loading} onClick={() => void regenerateFlow()}>
                重新生成 DAG
              </Button>
            </Space>
          </Form>
        </div>
      ) : null}
    </Space>
          ),
        },
      ]}
    />
  )
}