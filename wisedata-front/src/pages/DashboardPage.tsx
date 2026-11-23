import { Button, Card, Col, Row, Spin, Statistic, Typography } from 'antd'
import { MessageOutlined, RightOutlined } from '@ant-design/icons'
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { datasetApi, datasourceApi, etlApi, knowledgeApi, modelApi, platformJobApi } from '../api'
import { BRAND } from '../brand'

export default function DashboardPage() {
  const [stats, setStats] = useState({
    datasources: 0,
    datasets: 0,
    flows: 0,
    jobs: 0,
    terms: 0,
    models: 0,
    platformJobs: 0,
  })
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
      platformJobApi.list(20),
    ])
      .then(([ds, dset, flows, jobs, terms, models, platformJobs]) => {
        setStats({
          datasources: ds.length,
          datasets: dset.length,
          flows: flows.length,
          jobs: jobs.length,
          terms: terms.length,
          models: models.length,
          platformJobs: platformJobs.length,
        })
      })
      .finally(() => setLoading(false))
  }, [])

  return (
    <Spin spinning={loading}>
      <div>
        <Card
          style={{
            marginBottom: 24,
            background: 'linear-gradient(135deg, #1677ff 0%, #69b1ff 100%)',
            border: 'none',
          }}
          styles={{ body: { padding: '28px 32px' } }}
        >
          <Row align="middle" gutter={24}>
            <Col flex="auto">
              <Typography.Title level={3} style={{ color: '#fff', margin: 0 }}>
                {BRAND.fullCn}
              </Typography.Title>
              <Typography.Paragraph style={{ color: 'rgba(255,255,255,0.85)', marginBottom: 16, maxWidth: 520 }}>
                {BRAND.tagline}；用 AI 对话串联问数、ETL、Volume 与语义治理。
              </Typography.Paragraph>
              <Link to={BRAND.workbenchPath} style={{ marginRight: 12 }}>
                <Button type="default" size="large" icon={<MessageOutlined />}>
                  进入{BRAND.menuWorkbench} <RightOutlined />
                </Button>
              </Link>
              <Link to="/capabilities">
                <Button ghost size="large" style={{ color: '#fff', borderColor: 'rgba(255,255,255,0.65)' }}>
                  四大核心能力
                </Button>
              </Link>
            </Col>
          </Row>
        </Card>

        <h2 style={{ marginBottom: 24 }}>平台概览</h2>
        <Row gutter={[16, 16]}>
          <Col xs={24} sm={12} lg={8}>
            <Card>
              <Statistic title="数据源" value={stats.datasources} />
            </Card>
          </Col>
          <Col xs={24} sm={12} lg={8}>
            <Card>
              <Statistic title="数据集" value={stats.datasets} />
            </Card>
          </Col>
          <Col xs={24} sm={12} lg={8}>
            <Card>
              <Statistic title="ETL 流程" value={stats.flows} />
            </Card>
          </Col>
          <Col xs={24} sm={12} lg={8}>
            <Card>
              <Statistic title="ETL 作业" value={stats.jobs} />
            </Card>
          </Col>
          <Col xs={24} sm={12} lg={8}>
            <Card>
              <Statistic title="平台作业" value={stats.platformJobs} />
            </Card>
          </Col>
          <Col xs={24} sm={12} lg={8}>
            <Card>
              <Statistic title="业务术语" value={stats.terms} />
            </Card>
          </Col>
          <Col xs={24} sm={12} lg={8}>
            <Card>
              <Statistic title="模型配置" value={stats.models} />
            </Card>
          </Col>
        </Row>
      </div>
    </Spin>
  )
}