import { Button, Form, Input, message, Switch, Table } from 'antd'
import { useEffect, useState } from 'react'
import { pillarsApi } from '../api'

const DEFAULT_YAML = `rules:
  - id: order_id_null_rate
    type: null_rate
    datasetId: 1
    column: id
    threshold: 0.05
  - id: amount_range
    type: range
    column: amount
    threshold: 1000000
`

export default function DataQualityPage() {
  const [rules, setRules] = useState<Record<string, unknown>[]>([])

  const refresh = () => pillarsApi.listDqRules().then(setRules)

  useEffect(() => {
    refresh()
  }, [])

  const onSave = async (values: { code: string; name: string; yamlBody: string; etlGate: boolean }) => {
    await pillarsApi.saveDqRule({
      code: values.code,
      name: values.name,
      yamlBody: values.yamlBody,
      enabled: true,
      etlGate: values.etlGate,
    })
    message.success('规则已保存')
    refresh()
  }

  return (
    <div>
      <h2>数据质量 Data Quality</h2>
      <Form layout="vertical" onFinish={onSave} initialValues={{ yamlBody: DEFAULT_YAML, etlGate: true }}>
        <Form.Item name="code" label="规则编码" rules={[{ required: true }]}>
          <Input placeholder="dq_orders_core" />
        </Form.Item>
        <Form.Item name="name" label="名称" rules={[{ required: true }]}>
          <Input />
        </Form.Item>
        <Form.Item name="yamlBody" label="YAML 规则体" rules={[{ required: true }]}>
          <Input.TextArea rows={12} />
        </Form.Item>
        <Form.Item name="etlGate" label="嵌入 ETL 前置阻断" valuePropName="checked">
          <Switch />
        </Form.Item>
        <Button type="primary" htmlType="submit">
          保存规则
        </Button>
      </Form>
      <Table
        style={{ marginTop: 24 }}
        rowKey="id"
        dataSource={rules}
        columns={[
          { title: 'ID', dataIndex: 'id' },
          { title: '编码', dataIndex: 'code' },
          { title: 'ETL 门禁', dataIndex: 'etlGate', render: (v) => (v ? '是' : '否') },
          {
            title: '操作',
            render: (_, row) => (
              <Button
                size="small"
                onClick={async () => {
                  const run = await pillarsApi.runDqRule(Number(row.id))
                  message.info(`执行结果: ${String(run.status)}`)
                }}
              >
                立即执行
              </Button>
            ),
          },
        ]}
      />
    </div>
  )
}