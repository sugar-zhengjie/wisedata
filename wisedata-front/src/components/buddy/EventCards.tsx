import { Alert, Button, Card, Table, Typography } from 'antd'
import { Link } from 'react-router-dom'
import type { ChartSpec, ConversationEvent, PlatformJobRef } from '../../api/types'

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
    <Card size="small" title={chart.title ?? '查询结果'} style={{ marginTop: 8 }}>
      <Typography.Text type="secondary">
        {chart.chartType ?? 'chart'} · 预览 {chart.data.length} 行
      </Typography.Text>
      <Table
        size="small"
        pagination={{ pageSize: 5, hideOnSinglePage: true }}
        scroll={{ x: true }}
        rowKey={(_, i) => String(i)}
        columns={columns}
        dataSource={chart.data}
        style={{ marginTop: 8 }}
      />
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

export function RenderConversationEvents({
  events,
  jobRefs,
}: {
  events?: ConversationEvent[]
  jobRefs?: PlatformJobRef[]
}) {
  return (
    <>
      {events?.map((ev, i) => {
        if (ev.type === 'chart_spec') {
          const chart = (ev.payload?.chart ?? ev.payload) as ChartSpec | undefined
          return <ChartSpecCard key={i} chart={chart} />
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
        if (ev.type === 'flow_draft_ready') {
          const flowId = ev.payload?.flowId
          return (
            <Card key={i} size="small" title="ETL 草案已生成" style={{ marginTop: 8 }}>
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
        if (ev.type === 'clarification_required') {
          const hint = typeof ev.payload?.hint === 'string' ? ev.payload.hint : '请补充业务意图与时间范围等信息。'
          return (
            <Alert
              key={i}
              type="info"
              showIcon
              style={{ marginTop: 8 }}
              message="需要澄清"
              description={hint}
            />
          )
        }
        return null
      })}
      {!events?.some((e) => e.type === 'job_started') && jobRefs?.length ? (
        <JobStartedCard jobs={jobRefs} />
      ) : null}
    </>
  )
}