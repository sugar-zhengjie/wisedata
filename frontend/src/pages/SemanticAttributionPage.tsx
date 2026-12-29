import { Button, Form, Input, message } from 'antd'
import { useState } from 'react'
import { semanticApi } from '../api'

export default function SemanticAttributionPage() {
  const [form] = Form.useForm()
  const [result, setResult] = useState<string>('')

  const onRun = async () => {
    const v = await form.validateFields()
    const res = await semanticApi.attributeMetrics({
      metricCode: v.metricCode,
      baselineStart: v.baselineStart,
      currentStart: v.currentStart,
      timeColumn: v.timeColumn,
    })
    setResult(JSON.stringify(res, null, 2))
    message.success('归因完成')
  }

  return (
    <div>
      <h2>指标归因</h2>
      <Form form={form} layout="vertical" style={{ maxWidth: 480 }}>
        <Form.Item name="metricCode" label="指标 Code" rules={[{ required: true }]}>
          <Input />
        </Form.Item>
        <Form.Item name="timeColumn" label="时间列">
          <Input placeholder="metric_time" />
        </Form.Item>
        <Form.Item name="baselineStart" label="基线期开始">
          <Input />
        </Form.Item>
        <Form.Item name="currentStart" label="当期开始">
          <Input />
        </Form.Item>
        <Button type="primary" onClick={() => void onRun()}>
          沿公式归因
        </Button>
      </Form>
      {result && <pre style={{ marginTop: 16, background: '#f5f5f5', padding: 12 }}>{result}</pre>}
    </div>
  )
}