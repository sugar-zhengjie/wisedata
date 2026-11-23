import { Card, Col, Row, Statistic, Table, Tabs } from 'antd'
import { useEffect, useState } from 'react'
import { pillarsApi } from '../api'

export default function TcCatalogPage() {
  const [overview, setOverview] = useState<Record<string, number>>({})
  const [lineage, setLineage] = useState<Record<string, unknown> | null>(null)

  useEffect(() => {
    pillarsApi.tcCatalogOverview().then(setOverview)
    pillarsApi.tcLineageGraph().then(setLineage)
  }, [])

  const list = (lineage?.list as Record<string, unknown>[]) ?? []
  const edges = (lineage?.edges as Record<string, unknown>[]) ?? []

  return (
    <div>
      <h2>TC Catalog 多模态数据目录</h2>
      <Row gutter={16} style={{ marginBottom: 24 }}>
        <Col span={6}><Card><Statistic title="Table Catalog" value={overview.tables ?? 0} /></Card></Col>
        <Col span={6}><Card><Statistic title="Volume Catalog" value={overview.volumes ?? 0} /></Card></Col>
        <Col span={6}><Card><Statistic title="Model Catalog" value={overview.models ?? 0} /></Card></Col>
        <Col span={6}><Card><Statistic title="External Catalog" value={overview.externalMirrors ?? 0} /></Card></Col>
      </Row>
      <Tabs
        items={[
          {
            key: 'list',
            label: '列表视图',
            children: (
              <Table
                rowKey="id"
                dataSource={list}
                columns={[
                  { title: 'ID', dataIndex: 'id' },
                  { title: 'From', dataIndex: 'fromRef' },
                  { title: 'To', dataIndex: 'toRef' },
                  { title: '类型', dataIndex: 'edgeType' },
                ]}
              />
            ),
          },
          {
            key: 'graph',
            label: '图模式',
            children: (
              <Table
                rowKey={(r) => `${r.from}-${r.to}`}
                dataSource={edges}
                columns={[
                  { title: 'From', dataIndex: 'from' },
                  { title: 'To', dataIndex: 'to' },
                  { title: '类型', dataIndex: 'type' },
                ]}
              />
            ),
          },
        ]}
      />
    </div>
  )
}