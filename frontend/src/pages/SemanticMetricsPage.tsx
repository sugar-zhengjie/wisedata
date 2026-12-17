import { Button, Form, Input, Modal, Popconfirm, Select, Table, Tag, message } from 'antd'
import { useEffect, useState } from 'react'
import { semanticApi } from '../api'
import type { SemMetric } from '../api/types'

export default function SemanticMetricsPage() {
  const [data, setData] = useState<SemMetric[]>([])
  const [open, setOpen] = useState(false)
  const [editing, setEditing] = useState<SemMetric | null>(null)
  const [form] = Form.useForm()
  const [status, setStatus] = useState<string | undefined>()

  const load = () => semanticApi.listMetrics(status).then(setData)

  useEffect(() => {
    load()
  }, [status])

  const openEdit = (row?: SemMetric) => {
    setEditing(row ?? null)
    form.resetFields()
    if (row) {
      form.setFieldsValue(row)
    }
    setOpen(true)
  }

  return (
    <>
      <div style={{ marginBottom: 16, display: 'flex', gap: 8 }}>
        <Button type="primary" onClick={() => openEdit()}>
          新建指标（人工）
        </Button>
        <Select
          allowClear
          placeholder="状态筛选"
          style={{ width: 160 }}
          value={status}
          onChange={setStatus}
          options={[
            { value: 'DRAFT', label: '草案' },
            { value: 'PUBLISHED', label: '已发布' },
          ]}
        />
      </div>
      <Table
        rowKey="id"
        dataSource={data}
        columns={[
          { title: 'Code', dataIndex: 'code' },
          { title: '名称', dataIndex: 'name' },
          { title: '公式', dataIndex: 'formula', ellipsis: true },
          { title: '状态', dataIndex: 'status' },
          {
            title: '来源',
            dataIndex: 'origin',
            render: (v) => (v === 'AUTO' ? <Tag color="orange">自动</Tag> : <Tag>人工</Tag>),
          },
          {
            title: '置信度',
            dataIndex: 'confidence',
            render: (v) => (v != null ? `${(Number(v) * 100).toFixed(0)}%` : '—'),
          },
          {
            title: '操作',
            render: (_, row) => (
              <>
                <Button size="small" onClick={() => openEdit(row)}>
                  编辑
                </Button>
                <Button
                  size="small"
                  style={{ marginLeft: 8 }}
                  onClick={() => semanticApi.submitMetric(row.id!).then(() => message.success('已提交审批'))}
                >
                  提交治理
                </Button>
                <Popconfirm title="确认删除？" onConfirm={() => semanticApi.deleteMetric(row.id!).then(load)}>
                  <Button size="small" danger style={{ marginLeft: 8 }}>
                    删除
                  </Button>
                </Popconfirm>
              </>
            ),
          },
        ]}
      />
      <Modal
        open={open}
        title={editing ? '编辑指标' : '新建指标'}
        onCancel={() => setOpen(false)}
        onOk={async () => {
          const values = await form.validateFields()
          await semanticApi.saveMetric({ ...editing, ...values, id: editing?.id, origin: editing?.origin === 'AUTO' ? 'MANUAL' : editing?.origin ?? 'MANUAL' })
          message.info('保存后请确认公式与物理绑定正确')
          setOpen(false)
          load()
        }}
      >
        <Form form={form} layout="vertical">
          <Form.Item name="code" label="Code" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item name="name" label="名称" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item name="formula" label="公式" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item name="description" label="口径说明">
            <Input.TextArea rows={3} />
          </Form.Item>
        </Form>
      </Modal>
    </>
  )
}