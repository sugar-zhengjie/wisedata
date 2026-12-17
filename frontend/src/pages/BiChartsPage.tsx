import { Button, Card, Col, Empty, Row, Tag, Typography } from 'antd'
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { biApi } from '../api'
import type { BiChartCard } from '../api/types'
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

function exportReport(card: BiChartCard) {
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

export default function BiChartsPage() {
  const [cards, setCards] = useState<BiChartCard[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    let cancelled = false
    void biApi
      .listCharts()
      .then((list) => {
        if (!cancelled) setCards(list)
      })
      .catch((e: unknown) => {
        if (!cancelled) setError(e instanceof Error ? e.message : '加载图表失败')
      })
      .finally(() => {
        if (!cancelled) setLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [])

  return (
    <div>
      <Typography.Title level={4} style={{ marginBottom: 4 }}>
        BI 报表
      </Typography.Title>
      <Typography.Paragraph type="secondary">
        提示里写了图形、维度或指标就按你的要求做；没写就按当前结果自动匹配。报表可导出 CSV。
      </Typography.Paragraph>
      {error ? <Typography.Text type="danger">{error}</Typography.Text> : null}
      {!loading && cards.length === 0 ? (
        <Empty description="还没有报表。问数 FULL 运行并续跑之后，结果会出现在这里。" />
      ) : (
        <Row gutter={[16, 16]}>
          {cards.map((card) => (
            <Col key={card.id} xs={24} lg={12}>
              <Card
                loading={loading}
                title={card.title || '查询结果'}
                extra={
                  <Tag color={card.source === 'chart_spec' ? 'blue' : 'green'}>
                    {card.source === 'chart_spec' ? '问数结果' : '自动生成'}
                  </Tag>
                }
              >
                <Typography.Text type="secondary" style={{ display: 'block', marginBottom: 8 }}>
                  {card.question || '—'} · {formatWhen(card.createdAt)}
                </Typography.Text>
                <BiChartView chart={card.chart} />
                <div style={{ marginTop: 8, display: 'flex', gap: 12 }}>
                  <Button size="small" onClick={() => exportReport(card)} disabled={!card.chart?.data?.length}>
                    导出
                  </Button>
                  {card.sessionKey ? (
                    <Link to={`/workbench?session=${encodeURIComponent(card.sessionKey)}`}>打开对应问数会话</Link>
                  ) : null}
                </div>
              </Card>
            </Col>
          ))}
        </Row>
      )}
    </div>
  )
}
