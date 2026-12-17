import { Button, Form, Input, Modal, Popconfirm, Select, Table, Tabs, Tag, message } from 'antd'
import { useEffect, useState } from 'react'
import { semanticApi } from '../api'
import type { SemMetric } from '../api/types'

const METRIC_TYPES = [
  { value: 'ATOMIC', label: '原子指标' },
  { value: 'DERIVED', label: '派生指标' },
]
const TIME_PERIODS = ['DAY', 'WEEK', 'MONTH', 'QUARTER', 'YEAR']

export default function SemanticMetricsPage() {
  const [data, setData] = useState<SemMetric[]>([])
  const [published, setPublished] = useState<SemMetric[]>([])
  const [open, setOpen] = useState(false)
  const [editing, setEditing] = useState<SemMetric | null>(null)
  const [form] = Form.useForm()
  const [status, setStatus] = useState<string | undefined>()
  const [typeTab, setTypeTab] = useState<string>('ALL')
  const [previewOpen, setPreviewOpen] = useState(false)
  const [previewSql, setPreviewSql] = useState('')
  const metricType = Form.useWatch('metricType', form)

  const load = () => {
    void semanticApi.listMetrics(status).then(setData)
    void semanticApi.listPublishedMetrics().then(setPublished)
  }

  useEffect(() => {
    load()
  }, [status])

  const filtered = data.filter((m) => typeTab === 'ALL' || (m.metricType ?? 'ATOMIC') === typeTab)

  const openEdit = (row?: SemMetric) => {
    setEditing(row ?? null)
    form.resetFields()
    if (row) {
      form.setFieldsValue({ ...row, metricType: row.metricType ?? 'ATOMIC' })
    } else {
      form.setFieldsValue({ metricType: 'ATOMIC' })
    }
    setOpen(true)
  }

  const showDetail = (code: string) => {
    void semanticApi.metricDetail(code).then((detail) => {
      const preview = detail.sqlPreview as { sql?: string; message?: string } | undefined
      setPreviewSql(preview?.sql ?? detail.sqlPreviewError ?? JSON.stringify(detail, null, 2))
      setPreviewOpen(true)
    })
  }

  const columns = [
    { title: 'Code', dataIndex: 'code' },
    { title: '名称', dataIndex: 'name' },
    {
      title: '类型',
      dataIndex: 'metricType',
      render: (v: string) => <Tag>{v ?? 'ATOMIC'}</Tag>,
    },
    { title: '公式/依赖', render: (_: unknown, row: SemMetric) => row.metricType === 'DERIVED' ? `base #${row.baseMetricId}` : row.formula, ellipsis: true },
    { title: '状态', dataIndex: 'status' },
    {
      title: '操作',
      render: (_: unknown, row: SemMetric) => (
        <>
          <Button size="small" onClick={() => openEdit(row)}>编辑</Button>
          {row.status === 'PUBLISHED' ? (
            <Button size="small" style={{ marginLeft: 8 }} onClick={() => showDetail(row.code)}>口径/SQL</Button>
          ) : null}
          <Button size="small" style={{ marginLeft: 8 }} onClick={() => semanticApi.submitMetric(row.id!).then(() => message.success('已提交审批'))}>
            提交治理
          </Button>
          <Popconfirm title="确认删除？" onConfirm={() => semanticApi.deleteMetric(row.id!).then(load)}>
            <Button size="small" danger style={{ marginLeft: 8 }}>删除</Button>
          </Popconfirm>
        </>
      ),
    },
  ]

  return (
    <>
      <div style={{ marginBottom: 16, display: 'flex', gap: 8, flexWrap: 'wrap' }}>
        <Button type="primary" onClick={() => openEdit()}>新建指标</Button>
        <Select allowClear placeholder="状态筛选" style={{ width: 160 }} value={status} onChange={setStatus}
          options={[{ value: 'DRAFT', label: '草案' }, { value: 'PUBLISHED', label: '已发布' }]} />
      </div>
      <Tabs activeKey={typeTab} onChange={setTypeTab} items={[
        { key: 'ALL', label: '全部' },
        { key: 'ATOMIC', label: '原子' },
        { key: 'DERIVED', label: '派生' },
      ]} />
      <Table rowKey="id" dataSource={filtered} columns={columns} />
      <Modal open={open} title={editing ? '编辑指标' : '新建指标'} width={640}
        onCancel={() => setOpen(false)}
        onOk={async () => {
          const values = await form.validateFields()
          await semanticApi.saveMetric({
            ...editing,
            ...values,
            id: editing?.id,
            origin: editing?.origin === 'AUTO' ? 'MANUAL' : editing?.origin ?? 'MANUAL',
          })
          message.success('已保存草案')
          setOpen(false)
          load()
        }}
      >
        <Form form={form} layout="vertical">
          <Form.Item name="metricType" label="指标类型" rules={[{ required: true }]}>
            <Select options={METRIC_TYPES} />
          </Form.Item>
          <Form.Item name="code" label="Code" rules={[{ required: true }]}><Input /></Form.Item>
          <Form.Item name="name" label="名称" rules={[{ required: true }]}><Input /></Form.Item>
          {metricType === 'DERIVED' ? (
            <>
              <Form.Item name="baseMetricId" label="基础指标" rules={[{ required: true }]}>
                <Select options={published.map((m) => ({ value: m.id!, label: `${m.name} (${m.code})` }))} />
              </Form.Item>
              <Form.Item name="timePeriod" label="时间周期">
                <Select allowClear options={TIME_PERIODS.map((p) => ({ value: p, label: p }))} />
              </Form.Item>
              <Form.Item name="modifierJson" label="业务限定 (JSON AnalyticsFilter 数组)">
                <Input.TextArea rows={3} placeholder='[{"column":"region","op":"eq","value":"华东"}]' />
              </Form.Item>
            </>
          ) : (
            <Form.Item name="formula" label="公式" rules={[{ required: true }]}><Input /></Form.Item>
          )}
          <Form.Item name="unitCode" label="单位 code"><Input placeholder="yuan / wan_yuan" /></Form.Item>
          <Form.Item name="description" label="口径说明"><Input.TextArea rows={3} /></Form.Item>
        </Form>
      </Modal>
      <Modal open={previewOpen} title="指标口径 / SQL 预览" width={720} footer={null} onCancel={() => setPreviewOpen(false)}>
        <pre style={{ whiteSpace: 'pre-wrap', fontSize: 12 }}>{previewSql}</pre>
      </Modal>
    </>
  )
}