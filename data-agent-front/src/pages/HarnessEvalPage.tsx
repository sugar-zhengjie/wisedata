import { Button, Card, Col, message, Row, Statistic, Table } from 'antd'
import { useCallback, useEffect, useState } from 'react'
import { harnessApi } from '../api'

export default function HarnessEvalPage() {
  const [summary, setSummary] = useState<Record<string, unknown> | null>(null)
  const [goldenLoading, setGoldenLoading] = useState(false)

  const refresh = useCallback(() => {
    harnessApi.evalSummary().then(setSummary)
  }, [])

  useEffect(() => {
    refresh()
  }, [refresh])

  const runGolden = async () => {
    setGoldenLoading(true)
    try {
      const result = await harnessApi.runGoldenEval()
      message.success(
        `Golden 跑批完成：通过 ${String(result.passed ?? '?')}/${String(result.total ?? '?')}`,
      )
      refresh()
    } finally {
      setGoldenLoading(false)
    }
  }

  const runs = (summary?.recentRuns as Record<string, unknown>[]) ?? []

  return (
    <div>
      <h2 style={{ marginBottom: 24 }}>Harness 评测</h2>
      <Row gutter={16} style={{ marginBottom: 24 }}>
        <Col span={6}>
          <Card>
            <Statistic title="Agent 运行次数" value={Number(summary?.runCount ?? 0)} />
          </Card>
        </Col>
        <Col span={6}>
          <Card>
            <Statistic
              title="任务成功率"
              value={((Number(summary?.successRate ?? 0)) * 100).toFixed(1)}
              suffix="%"
            />
          </Card>
        </Col>
        <Col span={6}>
          <Card>
            <Statistic title="Prompt Tokens（运行表）" value={Number(summary?.promptTokens ?? 0)} />
          </Card>
        </Col>
        <Col span={6}>
          <Card>
            <Statistic title="Tool 调用次数" value={Number(summary?.toolCallCount ?? 0)} />
          </Card>
        </Col>
      </Row>
      <Row gutter={16} style={{ marginBottom: 24 }}>
        <Col span={6}>
          <Card>
            <Statistic title="Token（API 实测）" value={Number(summary?.tokenUsageApiTotal ?? 0)} />
          </Card>
        </Col>
        <Col span={6}>
          <Card>
            <Statistic title="Token（估计）" value={Number(summary?.tokenUsageEstimateTotal ?? 0)} />
          </Card>
        </Col>
        <Col span={6}>
          <Card>
            <Statistic
              title="语义 Golden 通过率"
              value={
                summary?.goldenPassRate != null
                  ? (Number(summary.goldenPassRate) * 100).toFixed(1)
                  : '—'
              }
              suffix={summary?.goldenPassRate != null ? '%' : undefined}
            />
          </Card>
        </Col>
        <Col span={6}>
          <Card>
            <Statistic
              title="平均语义相似度"
              value={
                summary?.avgSemanticSimilarity != null
                  ? Number(summary.avgSemanticSimilarity).toFixed(3)
                  : '—'
              }
            />
          </Card>
        </Col>
      </Row>
      <div style={{ marginBottom: 16 }}>
        <Button type="primary" loading={goldenLoading} onClick={runGolden}>
          运行语义 Golden Set
        </Button>
      </div>
      <Table
        rowKey="id"
        dataSource={runs}
        columns={[
          { title: 'ID', dataIndex: 'id' },
          { title: 'Agent', dataIndex: 'agentType' },
          { title: '成功', dataIndex: 'success', render: (v) => (v ? '是' : '否') },
          { title: '输入护栏', dataIndex: 'inputGuardrail' },
          { title: '耗时 ms', dataIndex: 'durationMs' },
          { title: 'Principal', dataIndex: 'principalId' },
        ]}
      />
    </div>
  )
}