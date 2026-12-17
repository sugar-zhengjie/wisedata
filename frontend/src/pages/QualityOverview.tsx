import { Button, Card, Col, Progress, Row, Segmented, Statistic, Table, Typography } from 'antd'
import { useEffect, useState, type CSSProperties } from 'react'
import { qualityApi } from '../api'
import type { DqOverview } from '../api/types'

const tile: CSSProperties = {
  background: '#fafafa',
  borderRadius: 8,
  padding: '12px 16px',
  minHeight: 88,
  boxSizing: 'border-box',
}

function StatGrid({ items }: { items: { title: string; value: number; extra?: string }[] }) {
  return (
    <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
      {items.map((item) => (
        <div key={item.title} style={tile}>
          <Statistic title={item.title} value={item.value} />
          {item.extra ? <Typography.Text type="secondary">{item.extra}</Typography.Text> : null}
        </div>
      ))}
    </div>
  )
}

export default function QualityOverview({ onConfigure }: { onConfigure: (datasetId: number) => void }) {
  const [data, setData] = useState<DqOverview | null>(null)
  const [error, setError] = useState('')
  const [range, setRange] = useState('d30')

  useEffect(() => {
    qualityApi.overview().then(setData).catch((e) => setError(String(e)))
  }, [])

  if (error) {
    return <Typography.Text type="danger">{error}</Typography.Text>
  }
  if (!data) {
    return <Typography.Text type="secondary">正在汇总质量概览…</Typography.Text>
  }

  const period = data.periods?.find((item) => item.key === range) ?? data.periods?.[0]
  const view = period ?? {
    key: 'latest',
    label: '最近一次',
    countExecutions: false,
    passPercent: data.passPercent,
    passed: data.passed,
    failed: data.failed,
    strongFailed: data.rules.strongFailed,
    weakFailed: data.rules.weakFailed,
    notRun: data.notRun,
    failedWithoutAlert: data.coverage.failedWithoutAlert,
    dimensions: data.dimensions,
    problemTables: data.problemTables,
    alertGaps: [] as DqOverview['gaps'],
  }
  const executed = view.passed + view.failed
  const unit = view.countExecutions ? '次' : '条'
  const card: CSSProperties = { width: '100%', height: '100%', display: 'flex', flexDirection: 'column' }
  const body: CSSProperties = { flex: 1, display: 'flex', flexDirection: 'column' }
  const gaps = [...data.gaps, ...(view.alertGaps ?? [])]

  return (
    <div>
      <div style={{ display: 'flex', justifyContent: 'flex-end', marginBottom: 12 }}>
        <Segmented
          value={view.key}
          options={(data.periods ?? [{ key: 'latest', label: '最近一次' }]).map((item) => ({ label: item.label, value: item.key }))}
          onChange={(value) => setRange(String(value))}
        />
      </div>
      <Row gutter={16} align="stretch">
        <Col span={12} style={{ display: 'flex' }}>
          <Card title={view.label} extra={data.updatedAt} style={card} styles={{ body }}>
            <div style={{ flex: 1, display: 'flex', gap: 24, alignItems: 'flex-start' }}>
              <div style={{ flex: '0 0 150px', display: 'flex', justifyContent: 'center', paddingTop: 8 }}>
                <Progress
                  type="circle"
                  percent={view.passPercent ?? 0}
                  size={132}
                  format={() => (
                    <div>
                      <div style={{ fontSize: view.passPercent == null ? 16 : 22 }}>
                        {view.passPercent == null ? '尚未执行' : `${view.passPercent}%`}
                      </div>
                      <div style={{ fontSize: 12, color: '#888' }}>{view.countExecutions ? '执行通过率' : '规则通过率'}</div>
                    </div>
                  )}
                />
              </div>
              <div style={{ flex: 1, minWidth: 0 }}>
                <Typography.Paragraph type="secondary" style={{ marginBottom: 8 }}>
                  {view.countExecutions ? '区间内执行' : '已执行'} {executed} {unit}，通过 {view.passed}，未通过 {view.failed}，未执行 {view.notRun}
                </Typography.Paragraph>
                {view.dimensions.length === 0 ? (
                  <Typography.Text type="secondary">尚未配置规则</Typography.Text>
                ) : view.dimensions.map((item) => {
                  const itemExecuted = item.passed + item.failed
                  return (
                    <div
                      key={item.name}
                      style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 12, height: 36, borderBottom: '1px solid #f0f0f0', whiteSpace: 'nowrap' }}
                    >
                      <span>{item.name}</span>
                      <span>{itemExecuted === 0 ? '未执行' : `${item.passed}/${itemExecuted}`}</span>
                    </div>
                  )
                })}
              </div>
            </div>
          </Card>
        </Col>
        <Col span={12} style={{ display: 'flex' }}>
          <Card title="规则与监控任务" style={card} styles={{ body }}>
            <Typography.Text type="secondary">规则</Typography.Text>
            <StatGrid
              items={[
                { title: '已配置', value: data.rules.configured, extra: `启用 ${data.rules.enabled}` },
                { title: '未执行', value: view.notRun },
                { title: '强规则未通过', value: view.strongFailed, extra: `强规则共 ${data.rules.strong}，未通过会阻断关联 ETL` },
                { title: '弱规则未通过', value: view.weakFailed, extra: `弱规则共 ${data.rules.weak}，未通过只告警` },
              ]}
            />
            <Typography.Text type="secondary" style={{ display: 'block', margin: '16px 0 8px' }}>监控任务</Typography.Text>
            <StatGrid
              items={[
                { title: '任务数', value: data.monitors.total, extra: `启用 ${data.monitors.enabled}` },
                { title: '手动触发', value: data.monitors.manual, extra: `ETL 完成后 ${data.monitors.afterEtl}` },
                { title: '全表范围', value: data.monitors.fullScope, extra: `按时间增量 ${data.monitors.partitionScope}` },
                { title: '未配置规则', value: data.monitors.withoutRules, extra: `未配置告警订阅 ${data.monitors.withoutSubscription}` },
              ]}
            />
          </Card>
        </Col>
      </Row>

      <Row gutter={16} align="stretch" style={{ marginTop: 16 }}>
        <Col span={12} style={{ display: 'flex' }}>
          <Card title="未通过的数据表" style={card} styles={{ body: { ...body, minHeight: 220 } }}>
            <Table
              size="small"
              rowKey="rank"
              pagination={false}
              dataSource={view.problemTables}
              locale={{ emptyText: view.countExecutions ? '该时间范围内没有未通过记录' : '最近一次执行均已通过' }}
              columns={[
                { title: '数据表', dataIndex: 'tableName' },
                { title: '项目 / 分层', dataIndex: 'location', ellipsis: true },
                { title: '监控任务', dataIndex: 'monitorName', ellipsis: true },
                { title: view.countExecutions ? '未通过次数' : '未通过规则', dataIndex: 'failedRules' },
                {
                  title: '强规则',
                  dataIndex: 'strongFailed',
                  render: (v: number) => (v > 0 ? <Typography.Text type="danger">{v}</Typography.Text> : v),
                },
                { title: '弱规则', dataIndex: 'weakFailed' },
                {
                  title: '',
                  width: 72,
                  render: (_, row) =>
                    row.datasetId ? (
                      <Button size="small" type="link" onClick={() => onConfigure(row.datasetId!)}>
                        配置
                      </Button>
                    ) : null,
                },
              ]}
            />
          </Card>
        </Col>
        <Col span={12} style={{ display: 'flex' }}>
          <Card title="配置覆盖" style={card} styles={{ body: { ...body, minHeight: 220 } }}>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, minmax(0, 1fr))', gap: 12, marginBottom: 16 }}>
              {[
                { title: '数据集', value: data.coverage.datasets },
                { title: '已配置监控', value: data.coverage.withMonitor },
                { title: '未配置监控', value: data.coverage.withoutMonitor },
                { title: '无执行记录', value: data.coverage.rulesNeverRun },
                { title: '未通过且未配置告警', value: view.failedWithoutAlert },
                { title: '产出触发未绑定流程', value: data.coverage.afterEtlMissingFlow },
              ].map((item) => (
                <div key={item.title} style={{ ...tile, minHeight: 72 }}>
                  <Statistic title={item.title} value={item.value} />
                </div>
              ))}
            </div>
            <Table
              size="small"
              rowKey={(row) => `${row.datasetId}-${row.gap}`}
              pagination={false}
              dataSource={gaps}
              locale={{ emptyText: '暂无待完善项' }}
              columns={[
                { title: '数据表', dataIndex: 'tableName' },
                { title: '项目 / 分层', dataIndex: 'location', ellipsis: true },
                { title: '待完善项', dataIndex: 'gap' },
                {
                  title: '',
                  width: 72,
                  render: (_, row) =>
                    row.datasetId ? (
                      <Button size="small" type="link" onClick={() => onConfigure(row.datasetId!)}>
                        配置
                      </Button>
                    ) : null,
                },
              ]}
            />
          </Card>
        </Col>
      </Row>
    </div>
  )
}
