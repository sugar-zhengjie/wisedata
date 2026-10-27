import { Card, Col, Row, Spin, Statistic } from 'antd'
import { useEffect, useState } from 'react'
import { datasetApi, datasourceApi, etlApi, knowledgeApi, modelApi } from '../api'

export default function DashboardPage() {
  const [stats, setStats] = useState({ datasources: 0, datasets: 0, flows: 0, jobs: 0, terms: 0, models: 0 })
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    setLoading(true)
    Promise.all([
      datasourceApi.list(),
      datasetApi.list(),
      etlApi.listFlows(),
      etlApi.listJobs({ page: 1, size: 1 }),
      knowledgeApi.listTerms(),
      modelApi.list(),
    ]).then(([ds, dset, flows, jobs, terms, models]) => {
      setStats({
        datasources: ds.length,
        datasets: dset.length,
        flows: flows.length,
        jobs: jobs.length,
        terms: terms.length,
        models: models.length,
      })
    }).finally(() => setLoading(false))
  }, [])

  return (
    <Spin spinning={loading}>
      <div>
        <h2 style={{ marginBottom: 24 }}>平台概览</h2>
        <Row gutter={[16, 16]}>
          <Col xs={24} sm={12} lg={8}>
            <Card><Statistic title="数据源" value={stats.datasources} /></Card>
          </Col>
          <Col xs={24} sm={12} lg={8}>
            <Card><Statistic title="数据集" value={stats.datasets} /></Card>
          </Col>
          <Col xs={24} sm={12} lg={8}>
            <Card><Statistic title="ETL 流程" value={stats.flows} /></Card>
          </Col>
          <Col xs={24} sm={12} lg={8}>
            <Card><Statistic title="ETL 作业" value={stats.jobs} /></Card>
          </Col>
          <Col xs={24} sm={12} lg={8}>
            <Card><Statistic title="业务术语" value={stats.terms} /></Card>
          </Col>
          <Col xs={24} sm={12} lg={8}>
            <Card><Statistic title="模型配置" value={stats.models} /></Card>
          </Col>
        </Row>
      </div>
    </Spin>
  )
}
