import { Drawer } from 'antd'
import type { BiChartCard, ChartSpec } from '../../api/types'
import AskTrustPanel, { type AskTrustPayload } from '../workbench/AskTrustPanel'

export function dataSourceKindLabel(kind?: string) {
  switch (kind) {
    case 'PUBLISHED_METRIC':
      return '已发布指标'
    case 'EXPLORE_SQL_OVERRIDE':
      return 'SQL'
    case 'EXPLORE_DSL':
      return '探索 DSL'
    default:
      return null
  }
}

export function cardToTrustPayload(card: BiChartCard): AskTrustPayload {
  return {
    provenance: card.provenance,
    sql: card.sql,
    compareSql: card.compareSql,
    degradeCode: card.degradeCode,
    metricCode: card.query?.metricCode,
    metricName: card.query?.metricName ?? card.provenance?.metricName,
    mandatoryFilterApplied: card.provenance?.mandatoryFilterApplied,
    rowPoliciesApplied: card.provenance?.rowPoliciesApplied,
  }
}

export default function BiProvenanceDrawer({
  open,
  onClose,
  card,
}: {
  open: boolean
  onClose: () => void
  card: BiChartCard | null
}) {
  const chart = card?.chart as ChartSpec | undefined
  return (
    <Drawer
      title={card?.title ? `查询依据 · ${card.title}` : '查询依据'}
      open={open}
      onClose={onClose}
      width={480}
    >
      {card ? <AskTrustPanel payload={cardToTrustPayload(card)} chart={chart} /> : null}
    </Drawer>
  )
}