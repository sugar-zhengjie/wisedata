import { Button, Card, Col, Empty, Input, Popconfirm, Row, Space, Tag, Typography, message } from 'antd'
import { useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { biApi, harnessApi } from '../api'
import type { AnalyticsQuery, BiChartCard, ChartSpec } from '../api/types'
import BiProvenanceDrawer, { dataSourceKindLabel } from '../components/bi/BiProvenanceDrawer'
import BiChartView from '../components/workbench/BiChartView'
import { formatDateTime } from '../utils/formatDateTime'

function csvCell(value: unknown) {
  const text = value == null ? '' : String(value)
  if (/[",\n]/.test(text)) return `"${text.replaceAll('"', '""')}"`
  return text
}

function exportCsv(card: BiChartCard) {
  const rows = card.chart?.data ?? []
  if (!rows.length) return
  const headers = Object.keys(rows[0])
  const lines = [headers.join(',')]
  for (const row of rows) {
    lines.push(headers.map((h) => csvCell(row[h])).join(','))
  }
  const blob = new Blob(['\uFEFF' + lines.join('\n')], { type: 'text/csv;charset=utf-8' })
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = `${(card.title || 'bi-report').replace(/[\\/:*?"<>|]/g, '_')}.csv`
  a.click()
  window.setTimeout(() => URL.revokeObjectURL(a.href), 1000)
}

function resolveReportId(card: BiChartCard): number | undefined {
  if (card.reportId != null) return card.reportId
  const match = /^report-(\d+)$/.exec(card.id)
  if (match) return Number(match[1])
  return undefined
}

async function exportXlsx(card: BiChartCard) {
  const reportId = resolveReportId(card)
  if (!reportId) return
  const res = await biApi.exportXlsx(reportId)
  const blob = res.data as Blob
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = `bi-report-${reportId}.xlsx`
  a.click()
  window.setTimeout(() => URL.revokeObjectURL(a.href), 1000)
}

type RunResult = {
  chart?: ChartSpec
  narrative?: string
  query?: AnalyticsQuery
  success?: boolean
  message?: string
  userMessage?: string
}

export default function BiChartsPage() {
  const [searchParams] = useSearchParams()
  const focusReportId = searchParams.get('reportId')
  const [cards, setCards] = useState<BiChartCard[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [crons, setCrons] = useState<Record<number, string>>({})
  const [trustCard, setTrustCard] = useState<BiChartCard | null>(null)

  const load = () => {
    setLoading(true)
    return biApi.listCharts()
      .then((list) => {
        setCards(list)
        setError(null)
      })
      .catch((e: unknown) => setError(e instanceof Error ? e.message : '加载图表失败'))
      .finally(() => setLoading(false))
  }

  useEffect(() => {
    void load()
    const onProjectChange = () => void load()
    window.addEventListener('wisedata-project-change', onProjectChange)
    return () => window.removeEventListener('wisedata-project-change', onProjectChange)
  }, [])

  const applyRun = (card: BiChartCard, result: RunResult) => {
    setCards((prev) => prev.map((item) => item.id === card.id
      ? {
          ...item,
          chart: result.chart ?? item.chart,
          narrative: result.narrative ?? item.narrative,
          query: result.query ?? item.query,
          error: result.success === false ? (result.userMessage ?? result.message) : undefined,
        }
      : item))
  }

  return (
    <div>
      <Typography.Title level={4} style={{ marginBottom: 4 }}>
        BI 报表
      </Typography.Title>
      <Typography.Paragraph type="secondary">
        打开页面会按保存的查询重跑。点图形可以沿该维度下钻。可导出 CSV / Excel，并按 cron 定时刷新。
        {' '}<Link to="/bi/dashboards">打开看板</Link>
      </Typography.Paragraph>
      {error ? <Typography.Text type="danger">{error}</Typography.Text> : null}
      {!loading && cards.length === 0 ? (
        <Empty description="还没有报表。问数得到结果后，会出现在这里。" />
      ) : (
        <Row gutter={[16, 16]}>
          {cards.map((card) => {
            const reportId = resolveReportId(card)
            return (
            <Col key={card.id} xs={24} lg={12}>
              <Card
                loading={loading}
                style={
                  focusReportId && reportId != null && focusReportId === String(reportId)
                    ? { outline: '2px solid #1677ff' }
                    : undefined
                }
                title={card.title || '查询结果'}
                extra={(
                  <Space size={8}>
                    <Tag>{card.chartType || card.chart?.chartType || 'chart'}</Tag>
                    {dataSourceKindLabel(card.dataSourceKind) ? (
                      <Tag color="processing">{dataSourceKindLabel(card.dataSourceKind)}</Tag>
                    ) : null}
                    {reportId ? (
                      <Popconfirm
                        title="删除这张报表？"
                        description="看板里引用这张报表的格子也会一并移除。"
                        okText="删除"
                        cancelText="取消"
                        okButtonProps={{ danger: true }}
                        onConfirm={() => void biApi.deleteReport(reportId).then(() => {
                          message.success('已删除')
                          void load()
                        }).catch((e: unknown) => message.error(e instanceof Error ? e.message : '删除失败'))}
                      >
                        <Button type="link" size="small" danger onClick={(e) => e.stopPropagation()}>
                          删除
                        </Button>
                      </Popconfirm>
                    ) : null}
                  </Space>
                )}
              >
                <Typography.Text type="secondary" style={{ display: 'block', marginBottom: 8 }}>
                  {card.question || '—'}
                </Typography.Text>
                <Typography.Text type="secondary" style={{ display: 'block', marginBottom: 8, fontSize: 12 }}>
                  创建时间：{formatDateTime(card.createdAt)}
                </Typography.Text>
                {card.error ? <Typography.Text type="danger">{card.error}</Typography.Text> : null}
                {card.chart ? (
                  <BiChartView
                    chart={card.chart}
                    onDrill={reportId ? (column, value) => {
                      void biApi.drillReport(reportId, column, value).then((result) => applyRun(card, result))
                    } : undefined}
                  />
                ) : null}
                {card.narrative ? (
                  <Typography.Paragraph style={{ marginTop: 8, marginBottom: 0 }}>{card.narrative}</Typography.Paragraph>
                ) : null}
                <div style={{ marginTop: 8, display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
                  <Button size="small" onClick={() => setTrustCard(card)}>溯源</Button>
                  <Button size="small" onClick={() => exportCsv(card)} disabled={!card.chart?.data?.length}>CSV</Button>
                  <Button size="small" onClick={() => void exportXlsx(card)} disabled={!reportId}>Excel</Button>
                  {reportId ? (
                    <Button size="small" onClick={() => void biApi.refreshReport(reportId).then((result) => applyRun(card, result as RunResult))}>
                      刷新
                    </Button>
                  ) : null}
                  {card.query ? (
                    <Button
                      size="small"
                      onClick={() =>
                        void biApi.markVerified(card.question || card.title || '问数', card.query!).then((row) => {
                          message.success(
                            <span>
                              已记为正确问数{' '}
                              <Button
                                type="link"
                                size="small"
                                style={{ padding: 0 }}
                                onClick={() =>
                                  void harnessApi.goldenFromVerified(row.id).then(() =>
                                    message.success('已加入 Harness Golden'),
                                  )
                                }
                              >
                                加入 Golden
                              </Button>
                            </span>,
                          )
                        })
                      }
                    >
                      标记正确
                    </Button>
                  ) : null}
                  {card.sessionKey ? (
                    <Link to={`/workbench?session=${encodeURIComponent(card.sessionKey)}`}>打开问数</Link>
                  ) : null}
                </div>
                {reportId ? (
                  <div style={{ marginTop: 8, display: 'flex', gap: 8 }}>
                    <Input
                      size="small"
                      placeholder="cron，例如 0 0 8 * * *"
                      value={crons[reportId] ?? card.cronExpr ?? ''}
                      onChange={(e) => setCrons((prev) => ({ ...prev, [reportId]: e.target.value }))}
                    />
                    <Button
                      size="small"
                      onClick={() => void biApi.scheduleReport(reportId, crons[reportId] ?? card.cronExpr ?? '').then(() => message.success('已保存定时'))}
                    >
                      定时
                    </Button>
                  </div>
                ) : null}
              </Card>
            </Col>
            )
          })}
        </Row>
      )}
      <BiProvenanceDrawer open={trustCard != null} onClose={() => setTrustCard(null)} card={trustCard} />
    </div>
  )
}
