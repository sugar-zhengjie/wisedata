import { Button, Card, Col, Row, Space, Statistic, Table, Tag, Typography, message } from 'antd'
import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { flywheelApi } from '../api'
import { usePagedList } from '../hooks/usePagedList'

type Summary = {
  windowDays?: number
  askTotal?: number
  clarifyRate?: number
  dslHitRate?: number
  verifiedHitRate?: number
  openInsights?: number
  lastGoldenPassRate?: number
  planStageCounts?: Record<string, number>
}

type AskEvent = {
  id: number
  eventType?: string
  outcome?: string
  metricCode?: string
  datasetId?: number
  durationMs?: number
  createdAt?: string
}

type Insight = {
  id: number
  insightType?: string
  title?: string
  detail?: string
  status?: string
  hitCount?: number
  actionStatus?: string
  lastError?: string
}

type ActionLog = {
  id: number
  actionType?: string
  responseSummary?: string
  triggerBy?: string
  createdAt?: string
}

const INSIGHT_LINKS: Record<string, string> = {
  TERM_GAP: '/knowledge/terms',
  DQ_BLOCK: '/quality/rules',
  NEED_ETL: '/etl/flows',
  GOLDEN_FAIL: '/harness/eval',
  VERIFIED_PROMOTE: '/harness/eval',
}

export default function AnalyticsFlywheelPage() {
  const [summary, setSummary] = useState<Summary | null>(null)
  const [days, setDays] = useState(7)
  const {
    records: events,
    loading: eventsLoading,
    pagination: eventsPagination,
    reload: reloadEvents,
  } = usePagedList((page, size) => flywheelApi.pageEvents({ page, size }))
  const {
    records: insights,
    loading: insightsLoading,
    pagination: insightsPagination,
    reload: reloadInsights,
  } = usePagedList((page, size) => flywheelApi.pageInsights({ page, size, status: 'OPEN' }))
  const {
    records: actionLogs,
    loading: actionLogLoading,
    pagination: actionLogPagination,
    reload: reloadActionLog,
  } = usePagedList((page, size) => flywheelApi.pageActionLog({ page, size }))

  const reloadSummary = useCallback(() => {
    flywheelApi.summary(days).then(setSummary)
  }, [days])

  useEffect(() => {
    reloadSummary()
    reloadEvents()
    reloadInsights()
    reloadActionLog()
  }, [reloadSummary, reloadEvents, reloadInsights, reloadActionLog])

  const refreshInsights = async () => {
    const r = await flywheelApi.refreshInsights()
    message.success(`已刷新建议规则，更新 ${String(r.refreshed ?? 0)} 条`)
    reloadInsights()
    reloadSummary()
  }

  const pct = (v?: number) => (v == null ? '—' : `${Math.round(v * 100)}%`)

  return (
    <div style={{ padding: 24 }}>
      <Typography.Title level={3}>数据飞轮</Typography.Title>
      <Typography.Paragraph type="secondary">
        问数轨迹、Golden 回归与治理建议闭环（近 {summary?.windowDays ?? days} 天）
      </Typography.Paragraph>
      <Space style={{ marginBottom: 16 }}>
        <Button type={days === 7 ? 'primary' : 'default'} onClick={() => setDays(7)}>
          7 天
        </Button>
        <Button type={days === 30 ? 'primary' : 'default'} onClick={() => setDays(30)}>
          30 天
        </Button>
        <Button onClick={() => void refreshInsights()}>扫描建议（管理员）</Button>
      </Space>
      <Row gutter={16} style={{ marginBottom: 24 }}>
        <Col span={4}>
          <Card><Statistic title="问数次数" value={summary?.askTotal ?? 0} /></Card>
        </Col>
        <Col span={4}>
          <Card><Statistic title="DSL 命中率" value={pct(summary?.dslHitRate)} /></Card>
        </Col>
        <Col span={4}>
          <Card><Statistic title="澄清率" value={pct(summary?.clarifyRate)} /></Card>
        </Col>
        <Col span={4}>
          <Card><Statistic title="Verified 命中" value={pct(summary?.verifiedHitRate)} /></Card>
        </Col>
        <Col span={4}>
          <Card><Statistic title="待处理建议" value={summary?.openInsights ?? 0} /></Card>
        </Col>
        <Col span={4}>
          <Card>
            <Statistic
              title="最近 Golden 通过率"
              value={summary?.lastGoldenPassRate == null ? '—' : pct(summary.lastGoldenPassRate)}
            />
          </Card>
        </Col>
      </Row>
      {summary?.planStageCounts && Object.keys(summary.planStageCounts).length > 0 ? (
        <Card title="Plan 阶段分布" style={{ marginBottom: 24 }}>
          <Table
            size="small"
            pagination={false}
            rowKey="stage"
            dataSource={Object.entries(summary.planStageCounts).map(([stage, count]) => ({ stage, count }))}
            columns={[
              { title: '阶段', dataIndex: 'stage' },
              { title: '次数', dataIndex: 'count', width: 100 },
            ]}
          />
        </Card>
      ) : null}
      <Row gutter={16}>
        <Col span={14}>
          <Card title="最近问数事件">
            <Table<AskEvent>
              rowKey="id"
              size="small"
              loading={eventsLoading}
              dataSource={events as AskEvent[]}
              pagination={eventsPagination}
              columns={[
                { title: '类型', dataIndex: 'eventType', width: 90 },
                { title: '结果', dataIndex: 'outcome', width: 90, render: (v) => <Tag>{v}</Tag> },
                { title: '指标', dataIndex: 'metricCode' },
                { title: '数据集', dataIndex: 'datasetId', width: 80 },
                { title: '耗时 ms', dataIndex: 'durationMs', width: 90 },
                { title: '时间', dataIndex: 'createdAt', width: 170 },
              ]}
            />
          </Card>
        </Col>
        <Col span={10}>
          <Card title="待处理建议">
            <Table<Insight>
              rowKey="id"
              size="small"
              loading={insightsLoading}
              dataSource={insights as Insight[]}
              pagination={insightsPagination}
              columns={[
                { title: '类型', dataIndex: 'insightType', width: 100 },
                { title: '标题', dataIndex: 'title' },
                {
                  title: '动作',
                  dataIndex: 'actionStatus',
                  width: 90,
                  render: (v) => <Tag>{v ?? 'NONE'}</Tag>,
                },
                {
                  title: '操作',
                  width: 200,
                  render: (_, row) => (
                    <Space>
                      {row.insightType && INSIGHT_LINKS[row.insightType] ? (
                        <Link to={INSIGHT_LINKS[row.insightType]}>跳转</Link>
                      ) : null}
                      <Button
                        type="link"
                        size="small"
                        onClick={() =>
                          void flywheelApi.applyInsight(row.id).then(() => {
                            message.success('已执行建议动作')
                            reloadInsights()
                            reloadActionLog()
                          })
                        }
                      >
                        执行
                      </Button>
                      <Button
                        type="link"
                        size="small"
                        onClick={() =>
                          void flywheelApi.dismissInsight(row.id).then(() => {
                            message.success('已忽略')
                            reloadInsights()
                          })
                        }
                      >
                        忽略
                      </Button>
                    </Space>
                  ),
                },
              ]}
            />
          </Card>
          <Card title="最近自动执行日志" style={{ marginTop: 16 }}>
            <Table<ActionLog>
              rowKey="id"
              size="small"
              loading={actionLogLoading}
              dataSource={actionLogs as ActionLog[]}
              pagination={actionLogPagination}
              columns={[
                { title: '动作', dataIndex: 'actionType', width: 120 },
                { title: '结果', dataIndex: 'responseSummary' },
                { title: '触发', dataIndex: 'triggerBy', width: 100 },
                { title: '时间', dataIndex: 'createdAt', width: 170 },
              ]}
            />
          </Card>
        </Col>
      </Row>
    </div>
  )
}