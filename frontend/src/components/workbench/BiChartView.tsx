import { Area, Bar, Column, DualAxes, Funnel, Line, Pie, Radar, Rose } from '@ant-design/plots'
import { Statistic, Table, Typography } from 'antd'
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

export default function BiChartView({
  chart,
  onDrill,
}: {
  chart: ChartSpec
  onDrill?: (column: string, value: string) => void
}) {
  const rows = coerceRows(chart)
  const loose = chart as LooseChart
  const x = chart.xField?.[0] ?? loose.xfield?.[0]
  const y = chart.yField?.[0] ?? loose.yfield?.[0]
  const y2 = chart.yField?.[1] ?? loose.yfield?.[1]
  const type = (chart.chartType ?? 'bar').toLowerCase()

  if (!rows.length || !x || !y) {
    return null
  }

  if (type === 'table') {
    const columns = Object.keys(rows[0] ?? {}).map((key) => ({ title: key, dataIndex: key, ellipsis: true }))
    return (
      <div className="workbench-chart" style={{ marginTop: 12 }}>
        <Table
          size="small"
          pagination={{ pageSize: 8, hideOnSinglePage: true }}
          scroll={{ x: true }}
          rowKey={(_, i) => String(i)}
          columns={columns}
          dataSource={rows}
          onRow={(row) => ({
            onClick: () => {
              if (onDrill && row[x] != null) onDrill(x, String(row[x]))
            },
          })}
        />
      </div>
    )
  }

  if (type === 'kpi') {
    const value = toNumber(rows[0]?.[y])
    return (
      <Statistic
        title={String(rows[0]?.[x] ?? chart.title ?? '指标')}
        value={value ?? 0}
        style={{ marginTop: 12 }}
      />
    )
  }

  if (!numericField(rows, y)) {
    return (
      <Typography.Text type="secondary" style={{ display: 'block', marginTop: 8 }}>
        数据更适合表格展示（共 {rows.length} 行）
      </Typography.Text>
    )
  }

  const plotRows = rows.map((r) => ({
    ...r,
    [y]: toNumber(r[y]) ?? 0,
    ...(y2 ? { [y2]: toNumber(r[y2]) ?? 0 } : {}),
  }))
  const height = 280
  const bindDrill = onDrill
    ? (plot: { chart?: { on?: (event: string, cb: (ev: { data?: { data?: Record<string, unknown> } }) => void) => void } }) => {
        const bind = (event: string) => {
          plot.chart?.on?.(event, (ev) => {
            const row = ev?.data?.data
            if (!row || row[x] == null || row['序列'] === '估计') return
            onDrill(x, String(row[x]))
          })
        }
        bind('element:click')
        bind('interval:click')
      }
    : undefined

  if (type === 'dual_axis' && y2) {
    return (
      <div className="workbench-chart" style={{ marginTop: 12, minHeight: height }}>
        <DualAxes
          data={plotRows}
          xField={x}
          height={height}
          autoFit
          legend={{ color: { position: 'top' } }}
          children={[
            { type: 'interval', yField: y },
            { type: 'line', yField: y2, style: { lineWidth: 2 }, axis: { y: { position: 'right' } } },
          ]}
        />
      </div>
    )
  }

  const common = {
    data: plotRows,
    xField: x,
    yField: y,
    height,
    autoFit: true,
    legend: chart.seriesField ? { color: { position: 'top' as const } } : false as const,
    animation: false,
    axis: { x: { title: false }, y: { title: false } },
    onReady: bindDrill,
    ...(chart.seriesField ? { colorField: chart.seriesField } : {}),
  }

  if (type === 'line') {
    return (
      <div className="workbench-chart" style={{ marginTop: 12, minHeight: height }}>
        <Line {...common} />
      </div>
    )
  }

  if (type === 'area') {
    return (
      <div className="workbench-chart" style={{ marginTop: 12, minHeight: height }}>
        <Area {...common} />
      </div>
    )
  }

  if (type === 'bar_horizontal') {
    return (
      <div className="workbench-chart" style={{ marginTop: 12, minHeight: height }}>
        <Bar {...common} />
      </div>
    )
  }

  if (type === 'pie') {
    return (
      <div className="workbench-chart" style={{ marginTop: 12, minHeight: height }}>
        <Pie
          data={plotRows}
          angleField={y}
          colorField={x}
          height={height}
          autoFit
          legend={{ color: { position: 'right' } }}
          animation={false}
          onReady={bindDrill}
        />
      </div>
    )
  }

  if (type === 'rose') {
    return (
      <div className="workbench-chart" style={{ marginTop: 12, minHeight: height }}>
        <Rose {...common} />
      </div>
    )
  }

  if (type === 'funnel') {
    return (
      <div className="workbench-chart" style={{ marginTop: 12, minHeight: height }}>
        <Funnel {...common} />
      </div>
    )
  }

  if (type === 'radar') {
    return (
      <div className="workbench-chart" style={{ marginTop: 12, minHeight: height }}>
        <Radar {...common} />
      </div>
    )
  }

  return (
    <div className="workbench-chart" style={{ marginTop: 12, minHeight: height }}>
      <Column {...common} stack={type === 'stacked_bar'} />
    </div>
  )
}
