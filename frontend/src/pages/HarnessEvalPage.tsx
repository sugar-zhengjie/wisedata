import {
  Alert,
  Button,
  Card,
  Col,
  Form,
  Input,
  InputNumber,
  Modal,
  Popconfirm,
  Row,
  Select,
  Space,
  Statistic,
  Switch,
  Table,
  Tag,
  message,
} from 'antd'
import { useCallback, useEffect, useState } from 'react'
import { harnessApi } from '../api'
import type { HarnessEvalGolden } from '../api/types'
import { useAsyncAction } from '../hooks/useAsyncAction'
import { useListBatchDelete } from '../hooks/useListBatchDelete'
import { usePagedList } from '../hooks/usePagedList'

const EVAL_MODES = [
  { value: 'REPLY', label: 'REPLY · 回复语义相似度' },
  { value: 'DSL', label: 'DSL · 解析结果 JSON' },
  { value: 'DSL_SQL', label: 'DSL_SQL · DSL + SQL 片段' },
]

const DSL_JSON_PLACEHOLDER = `{
  "metricCode": "sales_amount",
  "comparison": "none",
  "dimensions": ["region"]
}`

export default function HarnessEvalPage() {
  const [summary, setSummary] = useState<Record<string, unknown> | null>(null)
  const [goldenLoading, setGoldenLoading] = useState(false)
  const {
    records: goldenList,
    loading: goldenTableLoading,
    pagination: goldenPagination,
    reload: reloadGolden,
  } = usePagedList((page, size) => harnessApi.pageGolden({ page, size }))
  const [goldenOpen, setGoldenOpen] = useState(false)
  const [lastRun, setLastRun] = useState<Record<string, unknown> | null>(null)
  const [form] = Form.useForm<HarnessEvalGolden>()
  const evalMode = Form.useWatch('evalMode', form)
  const { withLoading, isLoading } = useAsyncAction()

  const refresh = useCallback(() => {
    harnessApi.evalSummary().then(setSummary)
    reloadGolden()
  }, [reloadGolden])

  const { rowSelection: goldenRowSelection, batchDeleteToolbar: goldenBatchDelete } =
    useListBatchDelete<HarnessEvalGolden>({
      onDeleteOne: (id) => harnessApi.deleteGolden(id),
      onAfter: refresh,
    })

  useEffect(() => {
    refresh()
  }, [refresh])

  const runGolden = async () => {
    setGoldenLoading(true)
    try {
      const result = await harnessApi.runGoldenEval()
      setLastRun(result)
      const dsl = result.dslEval as Record<string, unknown> | undefined
      message.success(
        `Golden 跑批：通过 ${String(result.passed ?? '?')}/${String(result.total ?? '?')}` +
          (dsl ? ` · DSL ${String(dsl.passed ?? '?')}/${String(dsl.total ?? '?')}` : ''),
      )
      refresh()
    } finally {
      setGoldenLoading(false)
    }
  }

  const openGolden = (row?: HarnessEvalGolden) => {
    form.resetFields()
    if (row) {
      form.setFieldsValue(row)
    } else {
      form.setFieldsValue({
        agentType: 'ANALYTICS',
        evalMode: 'DSL',
        minSimilarity: 0.75,
        enabled: true,
        expectedDslJson: DSL_JSON_PLACEHOLDER,
      })
    }
    setGoldenOpen(true)
  }

  const saveGolden = () =>
    withLoading('golden-save', async () => {
      await harnessApi.saveGolden(await form.validateFields())
      setGoldenOpen(false)
      await refresh()
    }, { successMessage: '已保存 Golden 用例' })

  const runs = (summary?.recentRuns as Record<string, unknown>[]) ?? []
  const dslResults =
    (lastRun?.dslEval as Record<string, unknown> | undefined)?.results as Record<string, unknown>[] | undefined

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

      <Space style={{ marginBottom: 16 }} wrap>
        <Button type="primary" loading={goldenLoading} onClick={runGolden}>
          运行 Golden 跑批（REPLY + DSL）
        </Button>
        <Button onClick={() => openGolden()}>新建 Golden 用例</Button>
        {goldenBatchDelete}
      </Space>

      <Card title="Golden 用例库" size="small" style={{ marginBottom: 24 }}>
        <Table
          rowKey="id"
          loading={goldenTableLoading}
          dataSource={goldenList}
          size="small"
          pagination={goldenPagination}
          rowSelection={goldenRowSelection}
          columns={[
            { title: 'Code', dataIndex: 'caseCode', width: 160 },
            { title: 'Agent', dataIndex: 'agentType', width: 100 },
            {
              title: '模式',
              dataIndex: 'evalMode',
              width: 100,
              render: (v: string) => <Tag>{v ?? 'REPLY'}</Tag>,
            },
            { title: '用户问题', dataIndex: 'userPrompt', ellipsis: true },
            {
              title: '启用',
              dataIndex: 'enabled',
              width: 72,
              render: (v) => (v === false ? '否' : '是'),
            },
            {
              title: '操作',
              width: 140,
              render: (_, row) => (
                <Space>
                  <Button size="small" onClick={() => openGolden(row)}>
                    编辑
                  </Button>
                  <Popconfirm
                    title="删除用例？"
                    onConfirm={() =>
                      withLoading(`del-${row.id}`, async () => {
                        await harnessApi.deleteGolden(row.id!)
                        await refresh()
                      })
                    }
                  >
                    <Button size="small" danger loading={isLoading(`del-${row.id}`)}>
                      删除
                    </Button>
                  </Popconfirm>
                </Space>
              ),
            },
          ]}
        />
      </Card>

      {dslResults?.length ? (
        <Card title="最近一次 DSL 跑批明细" size="small" style={{ marginBottom: 24 }}>
          <Table
            rowKey="caseCode"
            size="small"
            pagination={false}
            dataSource={dslResults}
            columns={[
              { title: '用例', dataIndex: 'caseCode' },
              { title: '模式', dataIndex: 'evalMode' },
              {
                title: '通过',
                dataIndex: 'passed',
                render: (v) => (v ? <Tag color="success">是</Tag> : <Tag color="error">否</Tag>),
              },
              { title: '说明', dataIndex: 'detail', ellipsis: true },
            ]}
          />
        </Card>
      ) : null}

      <Table
        rowKey="id"
        dataSource={runs}
        title={() => '近期 Agent 运行'}
        columns={[
          { title: 'ID', dataIndex: 'id' },
          { title: 'Agent', dataIndex: 'agentType' },
          { title: '成功', dataIndex: 'success', render: (v) => (v ? '是' : '否') },
          { title: '输入护栏', dataIndex: 'inputGuardrail' },
          { title: '耗时 ms', dataIndex: 'durationMs' },
          { title: 'Principal', dataIndex: 'principalId' },
        ]}
      />

      <Modal
        title="Golden 用例"
        open={goldenOpen}
        onCancel={() => !isLoading('golden-save') && setGoldenOpen(false)}
        onOk={saveGolden}
        confirmLoading={isLoading('golden-save')}
        width={720}
        destroyOnClose
      >
        <Form form={form} layout="vertical">
          <Form.Item name="id" hidden>
            <Input />
          </Form.Item>
          <Form.Item name="caseCode" label="用例编码" rules={[{ required: true }]}>
            <Input placeholder="analytics_dsl_sales_region" />
          </Form.Item>
          <Form.Item name="agentType" label="Agent 类型" rules={[{ required: true }]}>
            <Select options={[{ value: 'ANALYTICS', label: 'ANALYTICS' }, { value: 'ETL', label: 'ETL' }]} />
          </Form.Item>
          <Form.Item name="evalMode" label="评测模式" rules={[{ required: true }]}>
            <Select options={EVAL_MODES} />
          </Form.Item>
          <Form.Item name="userPrompt" label="用户问题" rules={[{ required: true }]}>
            <Input.TextArea rows={2} placeholder="看下销售额按区域" />
          </Form.Item>
          {evalMode === 'REPLY' ? (
            <Form.Item name="expectedReply" label="期望回复" rules={[{ required: true }]}>
              <Input.TextArea rows={3} />
            </Form.Item>
          ) : (
            <>
              <Form.Item
                name="expectedDslJson"
                label="期望 DSL（JSON）"
                rules={[{ required: true }]}
                extra="与 AnalyticsQuery 关键字段对齐：metricCode、comparison、dimensions 等"
              >
                <Input.TextArea rows={8} style={{ fontFamily: 'monospace' }} />
              </Form.Item>
              {evalMode === 'DSL_SQL' ? (
                <Form.Item name="expectedSqlContains" label="SQL 须包含片段">
                  <Input placeholder="如 is_test = 0" />
                </Form.Item>
              ) : null}
            </>
          )}
          <Space align="start" style={{ width: '100%' }}>
            <Form.Item name="minSimilarity" label="REPLY 最低相似度">
              <InputNumber min={0} max={1} step={0.05} style={{ width: 120 }} />
            </Form.Item>
            <Form.Item name="enabled" label="启用" valuePropName="checked">
              <Switch />
            </Form.Item>
          </Space>
        </Form>
        <Alert
          type="info"
          showIcon
          message="DSL 用例在「运行 Golden 跑批」时由 AnalyticsDslGoldenRunner 执行，不经过 LLM 回复对比。"
        />
      </Modal>
    </div>
  )
}