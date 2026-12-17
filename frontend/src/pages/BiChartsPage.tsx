import { Button, Card, Col, Empty, Input, Row, Tag, Typography, message } from 'antd'
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { biApi } from '../api'
import type { AnalyticsQuery, BiChartCard, ChartSpec } from '../api/types'
import BiChartView from '../components/buddy/BiChartView'

function formatWhen(iso?: string) {
  if (!iso) return ''
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return ''
  return d.toLocaleString('zh-CN', {
    month: 'numeric',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  })
}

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

async function exportXlsx(card: BiChartCard) {
  if (!card.reportId) return
  const res = await biApi.exportXlsx(card.reportId)
  const blob = res.data as Blob
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = `bi-report-${card.reportId}.xlsx`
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
  const [cards, setCards] = useState<BiChartCard[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [crons, setCrons] = useState<Record<number, string>>({})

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
          {cards.map((card) => (
            <Col key={card.id} xs={24} lg={12}>
              <Card
                loading={loading}
                title={card.title || '查询结果'}
                extra={<Tag>{card.chartType || card.chart?.chartType || 'chart'}</Tag>}
              >
                <Typography.Text type="secondary" style={{ display: 'block', marginBottom: 8 }}>
                  {card.question || '—'} · {formatWhen(card.createdAt)}
                </Typography.Text>
                {card.error ? <Typography.Text type="danger">{card.error}</Typography.Text> : null}
                {card.chart ? (
                  <BiChartView
                    chart={card.chart}
                    onDrill={card.reportId ? (column, value) => {
                      void biApi.drillReport(card.reportId!, column, value).then((result) => applyRun(card, result))
                    } : undefined}
                  />
                ) : null}
                {card.narrative ? (
                  <Typography.Paragraph style={{ marginTop: 8, marginBottom: 0 }}>{card.narrative}</Typography.Paragraph>
                ) : null}
                <div style={{ marginTop: 8, display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'center' }}>
                  <Button size="small" onClick={() => exportCsv(card)} disabled={!card.chart?.data?.length}>CSV</Button>
                  <Button size="small" onClick={() => void exportXlsx(card)} disabled={!card.reportId}>Excel</Button>
                  {card.reportId ? (
                    <Button size="small" onClick={() => void biApi.refreshReport(card.reportId!).then((result) => applyRun(card, result as RunResult))}>
                      刷新
                    </Button>
                  ) : null}
                  {card.query ? (
                    <Button
                      size="small"
                      onClick={() => void biApi.markVerified(card.question || card.title || '问数', card.query!).then(() => message.success('已记为正确问法'))}
                    >
                      标记正确
                    </Button>
                  ) : null}
                  {card.sessionKey ? (
                    <Link to={`/workbench?session=${encodeURIComponent(card.sessionKey)}`}>打开问数</Link>
                  ) : null}
                </div>
                {card.reportId ? (
                  <div style={{ marginTop: 8, display: 'flex', gap: 8 }}>
                    <Input
                      size="small"
                      placeholder="cron，例如 0 0 8 * * *"
                      value={crons[card.reportId] ?? card.cronExpr ?? ''}
                      onChange={(e) => setCrons((prev) => ({ ...prev, [card.reportId!]: e.target.value }))}
                    />
                    <Button
                      size="small"
                      onClick={() => void biApi.scheduleReport(card.reportId!, crons[card.reportId!] ?? card.cronExpr ?? '').then(() => message.success('已保存定时'))}
                    >
                      定时
                    </Button>
                  </div>
                ) : null}
              </Card>
            </Col>
          ))}
        </Row>
      )}
    </div>
  )
}
