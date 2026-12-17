import { Column, Line, Pie } from '@ant-design/plots'
import { Typography } from 'antd'
import type { ChartSpec } from '../../api/types'

function coerceRows(chart: ChartSpec): Record<string, unknown>[] {
  return (chart.data ?? []).slice(0, 500)
}

function toNumber(v: unknown): number | null {
  if (typeof v === 'number' && Number.isFinite(v)) return v
  if (typeof v === 'string' && v.trim() && !Number.isNaN(Number(v.trim()))) return Number(v.trim())
  return null
}

function numericField(rows: Record<string, unknown>[], field: string): boolean {
  return rows.some((r) => toNumber(r[field]) != null)
}

type LooseChart = ChartSpec & { xfield?: string[]; yfield?: string[] }

export default function BiChartView({ chart }: { chart: ChartSpec }) {
  const rows = coerceRows(chart)
  const loose = chart as LooseChart
  const x = chart.xField?.[0] ?? loose.xfield?.[0]
  const y = chart.yField?.[0] ?? loose.yfield?.[0]
  const type = (chart.chartType ?? 'bar').toLowerCase()

  if (!rows.length || !x || !y) {
    return null
  }

  if (!numericField(rows, y)) {
    return (
      <Typography.Text type="secondary" style={{ display: 'block', marginTop: 8 }}>
        数据更适合表格展示（共 {rows.length} 行）
      </Typography.Text>
    )
  }

  const plotRows = rows.map((r) => ({ ...r, [y]: toNumber(r[y]) ?? 0 }))
  const height = 280
  const common = {
    data: plotRows,
    xField: x,
    yField: y,
    height,
    autoFit: true,
    legend: false as const,
    animation: false,
    axis: { x: { title: false }, y: { title: false } },
  }

  if (type === 'line') {
    return (
      <div style={{ marginTop: 12, minHeight: height }}>
        <Line {...common} smooth point={{ size: 3 }} />
      </div>
    )
  }

  if (type === 'pie') {
    return (
      <div style={{ marginTop: 12, minHeight: height }}>
        <Pie
          data={plotRows}
          angleField={y}
          colorField={x}
          height={height}
          autoFit
          legend={{ color: { position: 'right' } }}
          animation={false}
        />
      </div>
    )
  }

  return (
    <div style={{ marginTop: 12, minHeight: height }}>
      <Column {...common} />
    </div>
  )
}