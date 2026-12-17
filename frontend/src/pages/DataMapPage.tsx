import { Card, Col, Drawer, Empty, Input, Row, Statistic, Table, Tag, Typography } from 'antd'
import { useCallback, useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { datasetApi, graphApi } from '../api'
import type { DsDataset, DsDatasetColumn } from '../api/types'

const LAYERS = [
  { key: 'ODS', title: 'ODS 贴源', color: 'blue' },
  { key: 'DWD', title: 'DWD 明细', color: 'cyan' },
  { key: 'DIM', title: 'DIM 维度', color: 'purple' },
  { key: 'DWS', title: 'DWS 汇总', color: 'geekblue' },
  { key: 'ADS', title: 'ADS 应用', color: 'green' },
] as const

type LayerKey = (typeof LAYERS)[number]['key'] | 'OTHER'

function layerOf(dataset: DsDataset): LayerKey {
  const layer = (dataset.layer ?? '').toUpperCase()
  return LAYERS.some((item) => item.key === layer) ? (layer as LayerKey) : 'OTHER'
}

function parseDatasetRef(ref: unknown): number | null {
  if (typeof ref !== 'string') return null
  const matched = /^dataset:(\d+)$/.exec(ref)
  return matched ? Number(matched[1]) : null
}

function formatWhen(iso?: string) {
  if (!iso) return '—'
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) return '—'
  return date.toLocaleString('zh-CN', { month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit' })
}

export default function DataMapPage() {
  const [datasets, setDatasets] = useState<DsDataset[]>([])
  const [edges, setEdges] = useState<{ fromId: number; toId: number }[]>([])
  const [keyword, setKeyword] = useState('')
  const [selectedId, setSelectedId] = useState<number | null>(null)
  const [columns, setColumns] = useState<DsDatasetColumn[]>([])
  const [loadingColumns, setLoadingColumns] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    setError(null)
    void datasetApi
      .listWarehouse()
      .then(setDatasets)
      .catch((e: unknown) => setError(e instanceof Error ? e.message : '加载数据集失败'))
    void graphApi
      .lineage()
      .then((graph) => {
        const next: { fromId: number; toId: number }[] = []
        for (const edge of graph.edges ?? []) {
          const fromId = parseDatasetRef(edge.from)
          const toId = parseDatasetRef(edge.to)
          if (fromId != null && toId != null) next.push({ fromId, toId })
        }
        setEdges(next)
      })
      .catch(() => setEdges([]))
  }, [])

  useEffect(() => {
    load()
    window.addEventListener('wisedata-project-change', load)
    return () => window.removeEventListener('wisedata-project-change', load)
  }, [load])

  const byId = useMemo(() => {
    const map = new Map<number, DsDataset>()
    for (const dataset of datasets) {
      if (dataset.id != null) map.set(dataset.id, dataset)
    }
    return map
  }, [datasets])

  const filtered = useMemo(() => {
    const q = keyword.trim().toLowerCase()
    if (!q) return datasets
    return datasets.filter((dataset) =>
      [dataset.name, dataset.code, dataset.storageRef, dataset.remark]
        .filter(Boolean)
        .some((text) => String(text).toLowerCase().includes(q)),
    )
  }, [datasets, keyword])

  const grouped = useMemo(() => {
    const buckets = new Map<LayerKey, DsDataset[]>()
    for (const layer of LAYERS) buckets.set(layer.key, [])
    buckets.set('OTHER', [])
    for (const dataset of filtered) {
      buckets.get(layerOf(dataset))!.push(dataset)
    }
    return buckets
  }, [filtered])

  const upstreamIds = useMemo(() => {
    if (selectedId == null) return new Set<number>()
    return new Set(edges.filter((edge) => edge.toId === selectedId).map((edge) => edge.fromId))
  }, [edges, selectedId])

  const downstreamIds = useMemo(() => {
    if (selectedId == null) return new Set<number>()
    return new Set(edges.filter((edge) => edge.fromId === selectedId).map((edge) => edge.toId))
  }, [edges, selectedId])

  const selected = selectedId == null ? undefined : byId.get(selectedId)

  useEffect(() => {
    if (selectedId == null) {
      setColumns([])
      return
    }
    let cancelled = false
    setLoadingColumns(true)
    void datasetApi
      .columns(selectedId)
      .then((rows) => {
        if (!cancelled) setColumns(rows)
      })
      .catch(() => {
        if (!cancelled) setColumns([])
      })
      .finally(() => {
        if (!cancelled) setLoadingColumns(false)
      })
    return () => {
      cancelled = true
    }
  }, [selectedId])

  const related = (ids: Set<number>) =>
    [...ids]
      .map((id) => byId.get(id))
      .filter((dataset): dataset is DsDataset => dataset != null)

  const columnsOf = (layer: LayerKey) => grouped.get(layer) ?? []

  return (
    <div>
      <Typography.Title level={4} style={{ marginBottom: 4 }}>
        数据地图
      </Typography.Title>
      <Typography.Paragraph type="secondary" style={{ marginBottom: 16 }}>
        当前项目的数仓分层。点一张表可以看字段，以及加工血缘里的上游和下游。
      </Typography.Paragraph>
      {error ? <Typography.Text type="danger">{error}</Typography.Text> : null}
      <Row gutter={16} style={{ marginBottom: 16 }}>
        <Col xs={12} md={6}>
          <Card size="small">
            <Statistic title="数仓表" value={datasets.length} />
          </Card>
        </Col>
        <Col xs={12} md={6}>
          <Card size="small">
            <Statistic title="加工关系" value={edges.length} />
          </Card>
        </Col>
        <Col xs={24} md={12}>
          <Input.Search
            allowClear
            placeholder="按名称、编码或表名搜索"
            value={keyword}
            onChange={(e) => setKeyword(e.target.value)}
            style={{ marginTop: 8 }}
          />
        </Col>
      </Row>
      {datasets.length === 0 && !error ? (
        <Empty description="当前项目还没有数仓表。登记 ODS 或跑完 ETL 后会出现在这里。" />
      ) : (
        <div style={{ display: 'flex', gap: 12, overflowX: 'auto', paddingBottom: 8 }}>
          {LAYERS.map((layer) => (
            <LayerColumn
              key={layer.key}
              title={layer.title}
              color={layer.color}
              datasets={columnsOf(layer.key)}
              selectedId={selectedId}
              upstreamIds={upstreamIds}
              downstreamIds={downstreamIds}
              onSelect={setSelectedId}
            />
          ))}
          {columnsOf('OTHER').length > 0 ? (
            <LayerColumn
              title="其他"
              color="default"
              datasets={columnsOf('OTHER')}
              selectedId={selectedId}
              upstreamIds={upstreamIds}
              downstreamIds={downstreamIds}
              onSelect={setSelectedId}
            />
          ) : null}
        </div>
      )}
      <Drawer
        title={selected?.name ?? '数据集'}
        open={selected != null}
        width={480}
        onClose={() => setSelectedId(null)}
      >
        {selected ? (
          <>
            <Typography.Paragraph type="secondary" style={{ marginTop: 0 }}>
              {selected.code}
              {selected.storageRef ? ` · ${selected.storageRef}` : ''}
              {` · ${selected.rowCount ?? 0} 行 · ${formatWhen(selected.updatedAt)}`}
            </Typography.Paragraph>
            <Tag color={LAYERS.find((layer) => layer.key === layerOf(selected))?.color}>{selected.layer || '未分层'}</Tag>
            <Typography.Title level={5}>上游</Typography.Title>
            <RelationList items={related(upstreamIds)} onSelect={setSelectedId} empty="没有登记上游" />
            <Typography.Title level={5}>下游</Typography.Title>
            <RelationList items={related(downstreamIds)} onSelect={setSelectedId} empty="没有登记下游" />
            <Typography.Title level={5}>字段</Typography.Title>
            <Table
              size="small"
              loading={loadingColumns}
              rowKey={(row) => String(row.id ?? row.columnName)}
              pagination={false}
              dataSource={columns}
              columns={[
                { title: '字段', dataIndex: 'columnName' },
                { title: '类型', dataIndex: 'columnType', width: 100 },
                { title: '说明', dataIndex: 'columnComment', ellipsis: true },
              ]}
            />
            <div style={{ marginTop: 16 }}>
              <Link to="/project/graphs">打开数据血缘</Link>
            </div>
          </>
        ) : null}
      </Drawer>
    </div>
  )
}

function LayerColumn({
  title,
  color,
  datasets,
  selectedId,
  upstreamIds,
  downstreamIds,
  onSelect,
}: {
  title: string
  color: string
  datasets: DsDataset[]
  selectedId: number | null
  upstreamIds: Set<number>
  downstreamIds: Set<number>
  onSelect: (id: number) => void
}) {
  return (
    <div style={{ minWidth: 220, flex: '1 0 220px', background: '#fafafa', borderRadius: 8, padding: 10 }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 8 }}>
        <Typography.Text strong>{title}</Typography.Text>
        <Tag color={color}>{datasets.length}</Tag>
      </div>
      {datasets.length === 0 ? (
        <Typography.Text type="secondary" style={{ fontSize: 12 }}>
          这一层还没有表
        </Typography.Text>
      ) : (
        datasets.map((dataset) => {
          const id = dataset.id
          const selected = id != null && id === selectedId
          const upstream = id != null && upstreamIds.has(id)
          const downstream = id != null && downstreamIds.has(id)
          const border = selected ? '#1677ff' : upstream ? '#69b1ff' : downstream ? '#95de64' : '#f0f0f0'
          return (
            <Card
              key={dataset.id ?? dataset.code}
              size="small"
              hoverable
              onClick={() => id != null && onSelect(id)}
              style={{ marginBottom: 8, borderColor: border, cursor: 'pointer' }}
            >
              <Typography.Text strong ellipsis style={{ display: 'block' }}>
                {dataset.name}
              </Typography.Text>
              <Typography.Text type="secondary" ellipsis style={{ display: 'block', fontSize: 12 }}>
                {dataset.code}
              </Typography.Text>
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                {dataset.rowCount ?? 0} 行
              </Typography.Text>
            </Card>
          )
        })
      )}
    </div>
  )
}

function RelationList({
  items,
  empty,
  onSelect,
}: {
  items: DsDataset[]
  empty: string
  onSelect: (id: number) => void
}) {
  if (!items.length) {
    return <Typography.Paragraph type="secondary">{empty}</Typography.Paragraph>
  }
  return (
    <div style={{ display: 'flex', flexWrap: 'wrap', gap: 8, marginBottom: 8 }}>
      {items.map((dataset) => (
        <Tag
          key={dataset.id}
          style={{ cursor: 'pointer' }}
          onClick={() => dataset.id != null && onSelect(dataset.id)}
        >
          {dataset.layer ? `${dataset.layer} · ` : ''}
          {dataset.name}
        </Tag>
      ))}
    </div>
  )
}
