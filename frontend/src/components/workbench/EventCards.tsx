import { Alert, Button, Card, Table, Typography } from 'antd'
import { Link } from 'react-router-dom'
import type { ChartSpec, ConversationEvent, PlatformJobRef } from '../../api/types'
import BiChartView from './BiChartView'
import AskTrustPanel, { type AskTrustPayload } from './AskTrustPanel'
import { eventOffersAskButtons } from './askTurnHelpers'

const CLARIFY_CATEGORY_TITLES: Record<string, string> = {
  PLAN_LLM_FAILED: '大模型规划失败',
  AMBIGUOUS_TABLE: '表选择不确定',
  COLUMN_NOT_FOUND: '数仓字段未找到',
  TABLE_NOT_FOUND: '未找到数仓表',
  SCHEMA_INDEX_EMPTY: 'Schema 索引未就绪',
  VALIDATION_FAILED: '问数方案校验失败',
  PLAN_FAILED: '未能生成问数方案',
}

function clarifyPrimaryTitle(payload: Record<string, unknown> | undefined): string {
  const cat = typeof payload?.clarifyCategory === 'string' ? payload.clarifyCategory : ''
  if (cat && CLARIFY_CATEGORY_TITLES[cat]) {
    return CLARIFY_CATEGORY_TITLES[cat]
  }
  const reason = payload?.reason
  if (typeof reason === 'string' && reason.startsWith('ask_compile_')) {
    return CLARIFY_CATEGORY_TITLES[reason.replace('ask_compile_', '').toUpperCase()] ?? '问数暂无法执行'
  }
  const metricOnly = payload?.reason === 'metric_not_matched'
  const hint = typeof payload?.message === 'string' ? payload.message : ''
  if (metricOnly) {
    if (hint.includes('已从问题识别') || hint.includes('分析要素')) {
      return '数仓字段未就绪'
    }
    return '请明确要查的指标'
  }
  return '需要澄清'
}

function clarifyDescription(payload: Record<string, unknown> | undefined): string {
  const primary = payload?.clarifyPrimaryMessage
  if (typeof primary === 'string' && primary.trim()) {
    return primary.trim()
  }
  const msg = payload?.message ?? payload?.hint
  return typeof msg === 'string' ? msg : '请补充业务意图与时间范围等信息。'
}

function csvCell(value: unknown) {
  const text = value == null ? '' : String(value)
  if (/[",\n]/.test(text)) return `"${text.replaceAll('"', '""')}"`
  return text
}

function downloadChart(chart: ChartSpec) {
  const rows = chart.data ?? []
  if (!rows.length) return
  const headers = Object.keys(rows[0])
  const lines = [headers.join(',')]
  for (const row of rows) {
    lines.push(headers.map((h) => csvCell(row[h])).join(','))
  }
  const blob = new Blob(['\uFEFF' + lines.join('\n')], { type: 'text/csv;charset=utf-8' })
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = `${(chart.title || 'bi-report').replace(/[\\/:*?"<>|]/g, '_')}.csv`
  a.click()
  window.setTimeout(() => URL.revokeObjectURL(a.href), 1000)
}

function ChartSpecCard({ chart }: { chart?: ChartSpec }) {
  if (!chart?.data?.length) {
    return <Typography.Text type="secondary">（无图表数据）</Typography.Text>
  }
  const columns = Object.keys(chart.data[0] ?? {}).slice(0, 6).map((k) => ({
    title: k,
    dataIndex: k,
    ellipsis: true,
  }))
  return (
    <Card
      size="small"
      title={chart.title ?? '查询结果'}
      style={{ marginTop: 8, maxWidth: '100%' }}
      extra={<Button size="small" onClick={() => downloadChart(chart)}>导出</Button>}
    >
      <Typography.Text type="secondary">
        {chart.chartType ?? 'chart'} · 预览 {chart.data.length} 行
      </Typography.Text>
      <BiChartView chart={chart} />
      <div className="workbench-chart" style={{ marginTop: 8 }}>
        <Table
          size="small"
          pagination={{ pageSize: 5, hideOnSinglePage: true }}
          scroll={{ x: true }}
          rowKey={(_, i) => String(i)}
          columns={columns}
          dataSource={chart.data}
        />
      </div>
    </Card>
  )
}

function JobStartedCard({ jobs }: { jobs?: PlatformJobRef[] }) {
  if (!jobs?.length) return null
  return (
    <Card size="small" title="后台作业已启动" style={{ marginTop: 8 }}>
      {jobs.map((j) => (
        <div key={`${j.platformJobId}-${j.refId}`} style={{ marginBottom: 4 }}>
          <Typography.Text>
            {j.jobType} · {j.status} · #{j.refId ?? j.platformJobId}
          </Typography.Text>
        </div>
      ))}
      <Button type="link" size="small" style={{ padding: 0 }}>
        <Link to="/platform/jobs">查看平台作业</Link>
      </Button>
    </Card>
  )
}

function AskFollowUpActions({
  onRecheckAsk,
  onDirectAsk,
  recheckLoading,
  directLoading,
  showDirect,
  roundLabel,
}: {
  onRecheckAsk?: () => void
  onDirectAsk?: () => void
  recheckLoading?: boolean
  directLoading?: boolean
  showDirect?: boolean
  roundLabel?: string
}) {
  if (!onRecheckAsk && !onDirectAsk) return null
  return (
    <div style={{ marginTop: 8 }}>
      {roundLabel ? (
        <Typography.Text type="secondary" style={{ fontSize: 11, display: 'block', marginBottom: 6 }}>
          {roundLabel} · 点这里操作（与右侧业务步骤无关）
        </Typography.Text>
      ) : null}
      <div style={{ display: 'flex', flexWrap: 'wrap', gap: 8 }}>
      {onRecheckAsk ? (
        <Button
          size="small"
          loading={recheckLoading}
          onClick={(e) => {
            e.stopPropagation()
            onRecheckAsk()
          }}
        >
          再检查问数
        </Button>
      ) : null}
      {showDirect && onDirectAsk ? (
        <Button
          type="primary"
          size="small"
          loading={directLoading}
          onClick={(e) => {
            e.stopPropagation()
            onDirectAsk()
          }}
        >
          直接问数
        </Button>
      ) : null}
      </div>
    </div>
  )
}

export function RenderConversationEvents({
  events,
  jobRefs,
  onRecheckAsk,
  onDirectAsk,
  recheckAskLoading,
  directAskLoading,
  askActionsRoundLabel,
}: {
  events?: ConversationEvent[]
  jobRefs?: PlatformJobRef[]
  onRecheckAsk?: () => void
  onDirectAsk?: () => void
  recheckAskLoading?: boolean
  directAskLoading?: boolean
  askActionsRoundLabel?: string
}) {
  const askRoundProp = askActionsRoundLabel ? { roundLabel: askActionsRoundLabel } : {}
  const chartForTrust = (() => {
    const ev = events?.find((e) => e.type === 'chart_spec')
    if (!ev) return undefined
    return (ev.payload?.chart ?? ev.payload) as ChartSpec | undefined
  })()
  return (
    <>
      {events?.map((ev, i) => {
        if (ev.type === 'ask_trust') {
          return (
            <Card key={i} size="small" title="问数可信" style={{ marginTop: 8 }}>
              <AskTrustPanel payload={(ev.payload ?? {}) as AskTrustPayload} chart={chartForTrust} />
            </Card>
          )
        }
        if (ev.type === 'chart_spec') {
          const chart = (ev.payload?.chart ?? ev.payload) as ChartSpec | undefined
          return (
            <div key={i}>
              <ChartSpecCard chart={chart} />
            </div>
          )
        }
        if (ev.type === 'ask_follow_up') {
          if (events?.some((e) => e.type === 'chart_spec')) {
            return null
          }
          const hint = typeof ev.payload?.hint === 'string' ? ev.payload.hint : ''
          return (
            <div key={i}>
              {hint ? (
                <Typography.Paragraph type="secondary" style={{ marginTop: 8, marginBottom: 0, fontSize: 12 }}>
                  {hint}
                </Typography.Paragraph>
              ) : null}
              <AskFollowUpActions
                onRecheckAsk={onRecheckAsk}
                onDirectAsk={onDirectAsk}
                recheckLoading={recheckAskLoading}
                directLoading={directAskLoading}
                showDirect
                {...askRoundProp}
              />
            </div>
          )
        }
        if (ev.type === 'dataset_profile') {
          const p = ev.payload ?? {}
          const cols = Array.isArray(p.columns) ? (p.columns as Record<string, unknown>[]) : []
          return (
            <Card key={i} size="small" title="数据画像（样本）" style={{ marginTop: 8 }}>
              <Typography.Text type="secondary">
                列数 {String(p.columnCount ?? '-')} · 样本行 {String(p.sampleRows ?? '-')}
              </Typography.Text>
              {cols.slice(0, 5).map((c, j) => (
                <Typography.Paragraph key={j} style={{ marginBottom: 2, marginTop: 4 }} type="secondary">
                  {String(c.column)}：空值率 {((Number(c.nullRate ?? 0) * 100).toFixed(0))}%
                  {c.distinctInSample != null ? ` · distinct ${String(c.distinctInSample)}` : ''}
                </Typography.Paragraph>
              ))}
            </Card>
          )
        }
        if (ev.type === 'analytics_degrade') {
          const msg = typeof ev.payload?.userMessage === 'string' ? ev.payload.userMessage : ''
          if (!msg) return null
          return (
            <Alert
              key={i}
              type="warning"
              showIcon
              style={{ marginTop: 8 }}
              message="查询提示"
              description={msg}
            />
          )
        }
        if (ev.type === 'insight') {
          const narrative = typeof ev.payload?.narrative === 'string' ? ev.payload.narrative : ''
          if (!narrative) return null
          return (
            <Alert
              key={i}
              type="info"
              showIcon
              style={{ marginTop: 8 }}
              message="解读"
              description={narrative}
            />
          )
        }
        if (ev.type === 'query_result') {
          return (
            <Alert
              key={i}
              type="success"
              showIcon
              style={{ marginTop: 8 }}
              message="语义 SQL 已执行"
              description={`返回 ${String(ev.payload?.rowCount ?? '-')} 行（只读）`}
            />
          )
        }
        if (ev.type === 'job_started') {
          return <JobStartedCard key={i} jobs={jobRefs} />
        }
        if (ev.type === 'approval_required') {
          return (
            <Alert
              key={i}
              type="warning"
              showIcon
              style={{ marginTop: 8 }}
              message="需要治理关注"
              description={<Link to="/governance/approvals">打开审批队列</Link>}
            />
          )
        }
        if (ev.type === 'data_not_ready_plan') {
          const p = (ev.payload?.plan ?? ev.payload) as Record<string, unknown>
          const next = Array.isArray(ev.payload?.nextSteps) ? (ev.payload.nextSteps as string[]) : []
          return (
            <Card key={i} size="small" title="问数前规划" style={{ marginTop: 8 }}>
              <Typography.Paragraph style={{ marginBottom: 4 }}>
                {typeof ev.payload?.message === 'string'
                  ? ev.payload.message
                  : '数据分层不足，需先清洗/入仓后再回答。'}
              </Typography.Paragraph>
              <Typography.Text>
                动作：{String(p.action ?? '-')} · 起点：{String(p.startLayer ?? '-')} · 置信度：
                {String(p.confidence ?? '-')}
              </Typography.Text>
              {Array.isArray(p.missingLayers) && p.missingLayers.length ? (
                <Typography.Paragraph type="secondary" style={{ marginBottom: 0, marginTop: 4 }}>
                  待补层：{(p.missingLayers as string[]).join(', ')}
                </Typography.Paragraph>
              ) : null}
              {next.length ? (
                <Typography.Paragraph type="secondary" style={{ marginBottom: 0, marginTop: 4 }}>
                  建议步骤：{next.join(' → ')}
                </Typography.Paragraph>
              ) : null}
            </Card>
          )
        }
        if (ev.type === 'warehouse_plan') {
          const p = ev.payload ?? {}
          return (
            <Card key={i} size="small" title="建仓计划" style={{ marginTop: 8 }}>
              <Typography.Text>
                动作：{String(p.action ?? '-')} · 起点层：{String(p.startLayer ?? '-')} · 置信度：
                {String(p.confidence ?? '-')}
              </Typography.Text>
              {Array.isArray(p.missingLayers) && p.missingLayers.length ? (
                <Typography.Paragraph type="secondary" style={{ marginBottom: 0, marginTop: 4 }}>
                  待补层：{p.missingLayers.join(', ')}
                </Typography.Paragraph>
              ) : null}
            </Card>
          )
        }
        if (ev.type === 'analytics_resumed') {
          return (
            <Alert
              key={i}
              type="success"
              showIcon
              style={{ marginTop: 8 }}
              message="ETL 完成，已自动续跑问数"
              description={
                typeof ev.payload?.originalQuestion === 'string'
                  ? `原问题：${ev.payload.originalQuestion}`
                  : '分层数据已就绪，以下是最新分析结果。'
              }
            />
          )
        }
        if (ev.type === 'analytics_resume_failed') {
          return (
            <Alert
              key={i}
              type="error"
              showIcon
              style={{ marginTop: 8 }}
              message="ETL 未完成，未续跑问数"
              description={typeof ev.payload?.error === 'string' ? ev.payload.error : '请检查流程运行记录后重试。'}
            />
          )
        }
        if (ev.type === 'ask_recheck_ok') {
          const hint = typeof ev.payload?.hint === 'string' ? ev.payload.hint : '检查通过，可执行问数。'
          return (
            <div key={i}>
              <Alert type="success" showIcon style={{ marginTop: 8 }} message="检查通过" description={hint} />
              <AskFollowUpActions
                onRecheckAsk={onRecheckAsk}
                onDirectAsk={onDirectAsk}
                recheckLoading={recheckAskLoading}
                directLoading={directAskLoading}
                showDirect
                {...askRoundProp}
              />
            </div>
          )
        }
        if (ev.type === 'ask_confirmation_required') {
          const hint = typeof ev.payload?.hint === 'string'
            ? ev.payload.hint
            : '条件已满足，可点「直接问数」执行。'
          return (
            <div key={i}>
              <Alert
                type="success"
                showIcon
                style={{ marginTop: 8 }}
                message="可以问数"
                description={hint}
              />
              <AskFollowUpActions
                onRecheckAsk={onRecheckAsk}
                onDirectAsk={onDirectAsk}
                recheckLoading={recheckAskLoading}
                directLoading={directAskLoading}
                showDirect
                {...askRoundProp}
              />
            </div>
          )
        }
        if (ev.type === 'build_confirmation_required') {
          const hint = typeof ev.payload?.hint === 'string'
            ? ev.payload.hint
            : '数仓分层不足，无法直接问数。若同意按规划清洗入仓，请在对话中回复「确认建仓」。'
          return (
            <Alert
              key={i}
              type="info"
              showIcon
              style={{ marginTop: 8 }}
              message="等待确认建仓"
              description={hint}
            />
          )
        }
        if (ev.type === 'workflow_next_actions') {
          const hint = typeof ev.payload?.hint === 'string' ? ev.payload.hint : ''
          if (!hint) return null
          return (
            <Alert
              key={i}
              type="warning"
              showIcon
              style={{ marginTop: 8 }}
              message="下一步请你选择"
              description={hint}
            />
          )
        }
        if (ev.type === 'flow_draft_ready') {
          const flowId = ev.payload?.flowId
          const awaiting = ev.payload?.awaitingResume === true
          return (
            <Card key={i} size="small" title="ETL 草案已生成" style={{ marginTop: 8 }}>
              {awaiting ? (
                <Typography.Paragraph type="secondary" style={{ marginBottom: 8 }}>
                  审批并 FULL 运行后，本对话将自动出现续跑结果（请保持此会话打开）。
                </Typography.Paragraph>
              ) : null}
              <Button type="link" size="small" style={{ padding: 0 }}>
                <Link to={flowId != null ? `/etl/flows/${flowId}` : '/etl/flows'}>
                  打开流程 #{String(flowId ?? '')}
                </Link>
              </Button>
            </Card>
          )
        }
        if (ev.type === 'data_quality_low_confidence') {
          const hint = typeof ev.payload?.hint === 'string' ? ev.payload.hint : '知识或置信度不足，请补充口径后再建仓。'
          return (
            <Alert
              key={i}
              type="warning"
              showIcon
              style={{ marginTop: 8 }}
              message="可答性不足"
              description={hint}
            />
          )
        }
        if (ev.type === 'warehouse_etl_failed') {
          const hint = typeof ev.payload?.message === 'string' ? ev.payload.message : '建仓 ETL 草案生成失败。'
          return (
            <div key={i}>
              <Alert
                type="warning"
                showIcon
                style={{ marginTop: 8 }}
                message="后台建仓未成功"
                description={hint}
              />
              <Typography.Text type="secondary" style={{ fontSize: 11, display: 'block', marginTop: 4 }}>
                问数图表若已生成仍可使用；建仓需到 ETL 流程页手动调整或重新提问。
              </Typography.Text>
            </div>
          )
        }
        if (ev.type === 'result_suspicious') {
          const hint = typeof ev.payload?.userHint === 'string' ? ev.payload.userHint : '结果可能不符合预期，请核对条件。'
          return (
            <Alert
              key={i}
              type="warning"
              showIcon
              style={{ marginTop: 8 }}
              message="结果提示"
              description={hint}
            />
          )
        }
        if (ev.type === 'loop_exhausted' || ev.type === 'loop_stuck') {
          const hint = typeof ev.payload?.userHint === 'string' ? ev.payload.userHint : '智能体步骤已达上限，请拆分问题后重试。'
          return (
            <Alert
              key={i}
              type="warning"
              showIcon
              style={{ marginTop: 8 }}
              message={ev.type === 'loop_stuck' ? '编排无进展已停止' : '流程未完整结束'}
              description={hint}
            />
          )
        }
        if (ev.type === 'ask_workflow_error') {
          const hint = typeof ev.payload?.message === 'string' ? ev.payload.message : '问数编排失败，请稍后重试。'
          const requestId = typeof ev.payload?.requestId === 'string' ? ev.payload.requestId : undefined
          return (
            <div key={i}>
              <Alert
                type="error"
                showIcon
                style={{ marginTop: 8 }}
                message="问数未能完成"
                description={
                  <>
                    {hint}
                    {requestId ? (
                      <Typography.Text type="secondary" style={{ display: 'block', fontSize: 11, marginTop: 6 }}>
                        请求编号：{requestId}
                      </Typography.Text>
                    ) : null}
                  </>
                }
              />
              <AskFollowUpActions
                onRecheckAsk={onRecheckAsk}
                onDirectAsk={onDirectAsk}
                recheckLoading={recheckAskLoading}
                directLoading={directAskLoading}
                {...askRoundProp}
              />
            </div>
          )
        }
        if (ev.type === 'prerequisites_required') {
          const hint = typeof ev.payload?.message === 'string' ? ev.payload.message : '问数前置条件未满足。'
          return (
            <div key={i}>
              <Alert
                type="warning"
                showIcon
                style={{ marginTop: 8 }}
                message="还缺这些才能问数"
                description={hint}
              />
              <AskFollowUpActions
                onRecheckAsk={onRecheckAsk}
                onDirectAsk={onDirectAsk}
                recheckLoading={recheckAskLoading}
                directLoading={directAskLoading}
                {...askRoundProp}
              />
            </div>
          )
        }
        if (ev.type === 'clarification_required') {
          const payload = (ev.payload ?? {}) as Record<string, unknown>
          const prereq = payload.reason === 'prerequisites'
          if (prereq) return null
          const title = clarifyPrimaryTitle(payload)
          const description = clarifyDescription(payload)
          const secondary = typeof payload.clarifySecondaryMessage === 'string'
            ? payload.clarifySecondaryMessage.trim()
            : ''
          const secondaryTitle = typeof payload.clarifySecondaryCategory === 'string'
            ? (CLARIFY_CATEGORY_TITLES[payload.clarifySecondaryCategory] ?? '补充说明')
            : '补充说明'
          const showDirect = payload.reason === 'metric_not_matched'
            || typeof payload.clarifyCategory === 'string'
          return (
            <div key={i}>
              <Alert
                type={payload.clarifyCategory === 'PLAN_LLM_FAILED' ? 'error' : 'info'}
                showIcon
                style={{ marginTop: 8 }}
                message={title}
                description={description}
              />
              {secondary ? (
                <Alert
                  type="warning"
                  showIcon
                  style={{ marginTop: 8 }}
                  message={secondaryTitle}
                  description={secondary}
                />
              ) : null}
              {onRecheckAsk || onDirectAsk ? (
                <AskFollowUpActions
                  onRecheckAsk={onRecheckAsk}
                  onDirectAsk={onDirectAsk}
                  recheckLoading={recheckAskLoading}
                  directLoading={directAskLoading}
                  showDirect={showDirect}
                  {...askRoundProp}
                />
              ) : null}
            </div>
          )
        }
        return null
      })}
      {(onRecheckAsk || onDirectAsk) && !eventOffersAskButtons(events) ? (
        <AskFollowUpActions
          onRecheckAsk={onRecheckAsk}
          onDirectAsk={onDirectAsk}
          recheckLoading={recheckAskLoading}
          directLoading={directAskLoading}
          showDirect
          {...askRoundProp}
        />
      ) : null}
      {!events?.some((e) => e.type === 'job_started') && jobRefs?.length ? (
        <JobStartedCard jobs={jobRefs} />
      ) : null}
    </>
  )
}