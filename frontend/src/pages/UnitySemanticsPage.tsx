import { Button, Card, Col, Input, Row, Statistic, Table } from 'antd'
import { useEffect, useState } from 'react'
import { pillarsApi } from '../api'

export default function UnitySemanticsPage() {
  const [ontology, setOntology] = useState<Record<string, unknown> | null>(null)
  const [query, setQuery] = useState('销售额趋势')
  const [nl2sql, setNl2sql] = useState<Record<string, unknown> | null>(null)
  const [accuracy, setAccuracy] = useState<Record<string, number>>({})

  useEffect(() => {
    pillarsApi.unityOntology().then(setOntology)
    pillarsApi.nl2sqlAccuracy().then(setAccuracy)
  }, [])

  const metrics = (ontology?.metrics as Record<string, unknown>[]) ?? []

  return (
    <div>
      <h2>Unity Semantics 统一语义层</h2>
      <Card style={{ marginBottom: 16 }}>
        <Row gutter={24}>
          <Col span={6}>
            <Statistic title="实体数" value={Number((ontology?.summary as Record<string, unknown>)?.entityCount ?? 0)} />
          </Col>
          <Col span={6}>
            <Statistic
              title="已发布指标"
              value={Number((ontology?.summary as Record<string, unknown>)?.publishedMetrics ?? 0)}
            />
          </Col>
          <Col span={6}>
            <Statistic
              title="无语义 NL2SQL 预估准确率"
              value={((accuracy.withoutSemantics ?? 0.67) * 100).toFixed(0)}
              suffix="%"
            />
          </Col>
          <Col span={6}>
            <Statistic
              title="完整语义层预估准确率"
              value={((accuracy.withPublishedSemantics ?? 0.92) * 100).toFixed(0)}
              suffix="%"
            />
          </Col>
        </Row>
      </Card>
      <Input.Search
        enterButton="NL2SQL"
        value={query}
        onChange={(e) => setQuery(e.target.value)}
        onSearch={async () => setNl2sql(await pillarsApi.nl2sql(query))}
      />
      {nl2sql && (
        <Card style={{ marginTop: 16 }} title="Unity NL2SQL">
          <pre style={{ whiteSpace: 'pre-wrap' }}>{JSON.stringify(nl2sql, null, 2)}</pre>
        </Card>
      )}
      <Table
        style={{ marginTop: 24 }}
        rowKey="id"
        dataSource={metrics}
        columns={[
          { title: 'ID', dataIndex: 'id' },
          { title: '编码', dataIndex: 'code' },
          { title: '名称', dataIndex: 'name' },
          { title: '状态', dataIndex: 'status' },
          { title: '公式', dataIndex: 'formula' },
        ]}
      />
      <Button type="link" href="/semantic/metrics">
        前往指标编辑
      </Button>
    </div>
  )
}