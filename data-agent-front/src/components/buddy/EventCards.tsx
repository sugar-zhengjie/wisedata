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
        return null
      })}
      {!events?.some((e) => e.type === 'job_started') && jobRefs?.length ? (
        <JobStartedCard jobs={jobRefs} />
      ) : null}
    </>
  )
}