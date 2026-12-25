import { Card, Col, Row, Statistic, Table, Tabs } from 'antd'
import { useEffect, useState } from 'react'
import { catalogApi, pillarsApi } from '../api'
import { usePagedList } from '../hooks/usePagedList'

export default function TcCatalogPage() {
  const [overview, setOverview] = useState<Record<string, number>>({})
  const [lineage, setLineage] = useState<Record<string, unknown> | null>(null)
  const {
    records: lineageRows,
    loading: lineageLoading,
    pagination: lineagePagination,
  } = usePagedList((page, size) => catalogApi.pageLineage({ page, size }))

  useEffect(() => {
    pillarsApi.tcCatalogOverview().then(setOverview)
    pillarsApi.tcLineageGraph().then(setLineage)
  }, [])

  const edges = (lineage?.edges as Record<string, unknown>[]) ?? []

  return (
    <div>
      <h2>资产目录总览</h2>
      <p style={{ color: '#666', marginTop: 0, maxWidth: 720 }}>
        汇总当前项目里已登记的表、文件卷、模型与外部镜像数量，并查看加工血缘边（与「数据血缘」同源，此处偏资产视角列表/图）。
      </p>
      <Row gutter={16} style={{ marginBottom: 24 }}>
        <Col span={6}><Card><Statistic title="表资产" value={overview.tables ?? 0} /></Card></Col>
        <Col span={6}><Card><Statistic title="文件卷" value={overview.volumes ?? 0} /></Card></Col>
        <Col span={6}><Card><Statistic title="模型资产" value={overview.models ?? 0} /></Card></Col>
        <Col span={6}><Card><Statistic title="外部镜像" value={overview.externalMirrors ?? 0} /></Card></Col>
      </Row>
      <Tabs
        items={[
          {
            key: 'list',
            label: '列表视图',
            children: (
              <Table
                rowKey={(r) => String(r.id ?? `${r.fromRef}-${r.toRef}`)}
                loading={lineageLoading}
                dataSource={lineageRows}
                pagination={lineagePagination}
                columns={[
                  { title: 'ID', dataIndex: 'id' },
                  { title: '起点', dataIndex: 'fromRef', ellipsis: true },
                  { title: '终点', dataIndex: 'toRef', ellipsis: true },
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
                  { title: '起点', dataIndex: 'from', ellipsis: true },
                  { title: '终点', dataIndex: 'to', ellipsis: true },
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