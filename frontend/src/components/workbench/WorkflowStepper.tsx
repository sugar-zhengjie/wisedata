import { CheckCircleOutlined, ReloadOutlined, SaveOutlined } from '@ant-design/icons'
import { Button, Form, Input, Space, Steps, Tag, Typography, message } from 'antd'
import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { conversationApi, etlApi } from '../../api'
import { isHttpTimeoutError } from '../../api/client'
import { workbenchStore } from '../../stores/workbenchStore'
import type { AgentResponse, WorkflowPlanDraft, WorkflowStep, WorkflowStepStatus } from '../../api/types'
import { roundLabelForWorkflowSteps } from './workflowUserTurn'

type Props = {
  sessionKey: string | null
  refreshToken?: number
  workflowUserTurn?: { userIndex: number; userCount: number } | null
  focusQuestion?: string
  focusUserTurnIndex?: number
  onAssistantResponse?: (res: AgentResponse) => void
  pollingEnabled?: boolean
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

/** 可点「确认问数」：执行前会再检查；未就绪则返回缺什么。 */
function stepCanConfirmAsk(step?: WorkflowStep): boolean {
  if (!step || step.id !== 'analytics_chart') return false
  if (step.status === 'success' || step.status === 'running') return false
  return step.status === 'waiting_user' || step.status === 'pending'
}

function stepReadyToExecute(step?: WorkflowStep): boolean {
  if (!step || step.id !== 'analytics_chart') return false
  if (step.status === 'success' || step.status === 'running') return false
  if (step.status !== 'waiting_user') return false
  const meta = step.meta ?? {}
  return meta.readyToExecute === true || meta.readyToExecute === 'true'
}

export default function WorkflowStepper({
  sessionKey,
  refreshToken,
  workflowUserTurn,
  focusQuestion,
  focusUserTurnIndex,
  onAssistantResponse,
  pollingEnabled = true,
}: Props) {
  const [steps, setSteps] = useState<WorkflowStep[]>([])
  const [planDraft, setPlanDraft] = useState<WorkflowPlanDraft>({})
  const [loading, setLoading] = useState(false)
  const [archivedView, setArchivedView] = useState(false)
  const [anchorMiss, setAnchorMiss] = useState(false)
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
      const res = await conversationApi.getWorkflowSteps(sessionKey, {
        userIndex: workflowUserTurn?.userIndex,
        userCount: workflowUserTurn?.userCount,
      })
      setSteps(res.steps ?? [])
      setArchivedView(Boolean(res.archived))
      setAnchorMiss(Boolean(res.anchorMiss))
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
  }, [sessionKey, planForm, workflowUserTurn?.userIndex, workflowUserTurn?.userCount])

  useEffect(() => {
    void fetchSteps()
  }, [fetchSteps, refreshToken])

  useEffect(() => {
    if (pollingEnabled) void fetchSteps()
  }, [pollingEnabled, fetchSteps])

  const pipelineMayAdvance = useMemo(
    () =>
      steps.some(
        (s) =>
          (s.id === 'etl_run' || s.id === 'analytics_chart') &&
          ['pending', 'running', 'waiting_user'].includes(s.status),
      ),
    [steps],
  )

  const chartStep = useMemo(() => steps.find((s) => s.id === 'analytics_chart'), [steps])
  const understandStep = useMemo(() => steps.find((s) => s.id === 'understand'), [steps])
  const confirmAskPending = useMemo(() => stepCanConfirmAsk(chartStep), [chartStep])
  const readyToExecute = useMemo(() => stepReadyToExecute(chartStep), [chartStep])
  const askFocus = useMemo(
    () =>
      focusQuestion && focusUserTurnIndex != null
        ? { question: focusQuestion, userTurnIndex: focusUserTurnIndex }
        : undefined,
    [focusQuestion, focusUserTurnIndex],
  )

  const showSideAskButtons = useMemo(() => {
    if (archivedView || !confirmAskPending || !askFocus) {
      return false
    }
    return true
  }, [confirmAskPending, archivedView, askFocus])

  const pipelineBusy = useMemo(
    () => workflowActive(steps) || pipelineMayAdvance,
    [steps, pipelineMayAdvance],
  )

  useEffect(() => {
    workbenchStore.setState({ workflowPipelineBusy: Boolean(sessionKey && pipelineBusy) })
  }, [sessionKey, pipelineBusy])

  useEffect(() => {
    if (!pollingEnabled || !sessionKey || anchorMiss) return
    if (archivedView && !pipelineMayAdvance) return
    const ms = steps.length === 0 ? 10000 : pipelineBusy ? 4000 : 12000
    const id = window.setInterval(() => void fetchSteps(), ms)
    return () => window.clearInterval(id)
  }, [sessionKey, steps, fetchSteps, archivedView, anchorMiss, pipelineMayAdvance, pollingEnabled, pipelineBusy])

  const showPlanEditor = useMemo(() => {
    if (archivedView) return false
    if (!Object.keys(planDraft).length) return false
    const planStep = steps.find((s) => s.id === 'plan')
    return planStep != null && planStep.status !== 'skipped' && planStep.status !== 'pending'
  }, [planDraft, steps, archivedView])

  const beginLongAskAction = (kind: 'recheck' | 'direct') => {
    workbenchStore.setState({
      recheckAskLoading: kind === 'recheck',
      directAskLoading: kind === 'direct',
      workflowRefreshToken: workbenchStore.getState().workflowRefreshToken + 1,
    })
    message.success(kind === 'direct' ? '已提交直接问数，正在执行…' : '已提交再检查…')
  }

  const finishLongAskAction = () => {
    workbenchStore.setState({ recheckAskLoading: false, directAskLoading: false })
  }

  const onLongAskTimeout = () => {
    workbenchStore.setState((prev) => ({
      awaitingServerReply: true,
      workflowRefreshToken: prev.workflowRefreshToken + 1,
    }))
    message.warning('请求等待超时，服务端可能仍在执行；将自动刷新步骤与对话。')
  }

  const recheckAsk = async () => {
    if (!sessionKey) return
    setLoading(true)
    beginLongAskAction('recheck')
    try {
      const res = await conversationApi.recheckAsk(sessionKey, askFocus)
      const blocked = res.events?.some(
        (e) => e.type === 'clarification_required' || e.type === 'prerequisites_required',
      )
      if (blocked) {
        message.warning('条件尚未满足，请按助手说明补齐')
      } else if (res.events?.some((e) => e.type === 'ask_recheck_ok')) {
        message.success('检查通过')
      }
      workbenchStore.setState({ awaitingServerReply: false })
      onAssistantResponse?.(res)
      await fetchSteps()
    } catch (e) {
      if (isHttpTimeoutError(e)) {
        onLongAskTimeout()
      } else {
        message.error(e instanceof Error ? e.message : '再检查失败')
      }
    } finally {
      setLoading(false)
      finishLongAskAction()
    }
  }

  const directAsk = async () => {
    if (!sessionKey) return
    setLoading(true)
    beginLongAskAction('direct')
    try {
      const res = await conversationApi.directAsk(sessionKey, askFocus)
      const blocked = res.events?.some(
        (e) => e.type === 'clarification_required' || e.type === 'prerequisites_required',
      )
      if (blocked) {
        message.warning('条件尚未满足，请先「再检查问数」')
      } else {
        message.success('问数已执行')
      }
      workbenchStore.setState({ awaitingServerReply: false })
      onAssistantResponse?.(res)
      await fetchSteps()
    } catch (e) {
      if (isHttpTimeoutError(e)) {
        onLongAskTimeout()
      } else {
        message.error(e instanceof Error ? e.message : '直接问数失败')
      }
    } finally {
      setLoading(false)
      finishLongAskAction()
    }
  }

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
        发送问数消息后，此处显示业务步骤进度。
      </Typography.Text>
    )
  }

  if (anchorMiss) {
    return (
      <Typography.Text type="secondary" style={{ fontSize: 12 }}>
        该条用户消息未产生独立 Workflow（常见于被路由到 ETL 闲聊而非问数规划）。请新开会话用问数重试，或点最新一问查看当前进度。
      </Typography.Text>
    )
  }

  if (!steps.length) {
    return (
      <Typography.Text type="secondary" style={{ fontSize: 12 }}>
        暂无业务步骤（发送问数后此处会出现规划、澄清、建仓、问数等环节）。
      </Typography.Text>
    )
  }

  return (
    <Space direction="vertical" size={8} style={{ width: '100%' }}>
      {workflowUserTurn ? (
        <Tag color={archivedView ? 'default' : 'processing'} style={{ fontSize: 13, fontWeight: 600, padding: '4px 10px' }}>
          {roundLabelForWorkflowSteps(
            workflowUserTurn.userIndex + 1,
            workflowUserTurn.userCount,
            archivedView,
          )}
        </Tag>
      ) : (
        <Typography.Text strong style={{ fontSize: 13 }}>
          业务步骤
        </Typography.Text>
      )}
      {understandStep?.summary ? (
        <Typography.Text type="secondary" style={{ fontSize: 11, display: 'block' }}>
          本轮回题：{String(understandStep.summary)}
        </Typography.Text>
      ) : null}
      {archivedView ? (
        <Typography.Text type="secondary" style={{ fontSize: 11 }}>
          点击左侧对应轮次的「你的问题」或最新一问，可切换查看。
        </Typography.Text>
      ) : null}

      {showSideAskButtons ? (
        <Space direction="vertical" style={{ width: '100%' }}>
          <Typography.Text type="secondary" style={{ fontSize: 11 }}>
            针对左侧选中的第 {askFocus!.userTurnIndex + 1} 轮问题操作（会自动同步本侧步骤）
          </Typography.Text>
          <Button block loading={loading} onClick={() => void recheckAsk()}>
            再检查问数
          </Button>
          <Button
            type="primary"
            block
            icon={<CheckCircleOutlined />}
            loading={loading}
            onClick={() => void directAsk()}
          >
            直接问数
          </Button>
        </Space>
      ) : confirmAskPending && !archivedView ? (
        <Typography.Text type="secondary" style={{ fontSize: 11 }}>
          请点左侧<strong>该轮助手回复</strong>（带「第 N 轮」Tag）下方的「再检查问数 / 直接问数」，不要沿用别的轮次。
        </Typography.Text>
      ) : null}
      {showSideAskButtons && !readyToExecute ? (
        <Typography.Text type="secondary" style={{ fontSize: 11 }}>
          先点「再检查问数」；通过后「直接问数」可用。
        </Typography.Text>
      ) : null}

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
          if (s.id === 'analytics_chart' && s.status === 'success') {
            const reportId = meta.reportId != null ? Number(meta.reportId) : undefined
            descParts.push(
              <div key="bi">
                <Link
                  to={reportId != null ? `/bi/charts?reportId=${reportId}` : '/bi/charts'}
                  style={{ fontSize: 12 }}
                >
                  打开 BI 报表{reportId != null ? ` #${reportId}` : ''}
                </Link>
              </div>,
            )
          }
          if (s.id === 'bi_dashboard' && s.status === 'success') {
            const dashboardId = meta.dashboardId != null ? Number(meta.dashboardId) : undefined
            descParts.push(
              <div key="dash">
                <Link
                  to={dashboardId != null ? `/bi/dashboards/${dashboardId}` : '/bi/dashboards'}
                  style={{ fontSize: 12 }}
                >
                  打开 BI 看板{dashboardId != null ? ` #${dashboardId}` : ''}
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
              <Input placeholder="PARTIAL / REUSE / …" />
            </Form.Item>
            <Form.Item name="startLayer" label="起点层">
              <Input placeholder="ODS / DWD / …" />
            </Form.Item>
            <Form.Item name="buildLayers" label="建仓层（逗号分隔）">
              <Input placeholder="DWD, DWS" />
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
  )
}