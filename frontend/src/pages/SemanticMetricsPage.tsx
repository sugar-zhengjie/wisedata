import { Alert, Button, Form, Input, Modal, Popconfirm, Select, Table, Tabs, Tag, message } from 'antd'
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { semanticApi } from '../api'
import type { SemMetric } from '../api/types'
import ListKeywordSearch from '../components/ListKeywordSearch'
import { useDebouncedValue } from '../hooks/useDebouncedValue'
import { useListBatchDelete } from '../hooks/useListBatchDelete'
import { usePagedList } from '../hooks/usePagedList'

const METRIC_TYPES = [
  { value: 'ATOMIC', label: '原子指标' },
  { value: 'DERIVED', label: '派生指标' },
  { value: 'COMPOSITE', label: '复合指标 (compose/window)' },
]
const EXPRESSION_KINDS = [
  { value: 'SQL_AGG', label: 'SQL 聚合' },
  { value: 'COMPOSE', label: 'Compose 表达式' },
  { value: 'WINDOW', label: '窗口指标' },
  { value: 'COLUMN', label: '物化列' },
]
const TIME_PERIODS = ['DAY', 'WEEK', 'MONTH', 'QUARTER', 'YEAR']

export default function SemanticMetricsPage() {
  const [status, setStatus] = useState<string | undefined>()
  const [typeTab, setTypeTab] = useState<string>('ALL')
  const [keyword, setKeyword] = useState('')
  const debouncedKeyword = useDebouncedValue(keyword)
  const { records, loading, pagination, reload } = usePagedList(
    (page, size) =>
      semanticApi.pageMetrics({
        page,
        size,
        status,
        metricType: typeTab === 'ALL' ? undefined : typeTab,
        keyword: debouncedKeyword || undefined,
      }),
    [status, typeTab, debouncedKeyword],
  )
  const [published, setPublished] = useState<SemMetric[]>([])
  const [publishApproval, setPublishApproval] = useState(false)
  const [open, setOpen] = useState(false)
  const [editing, setEditing] = useState<SemMetric | null>(null)
  const [form] = Form.useForm()
  const [previewOpen, setPreviewOpen] = useState(false)
  const [previewSql, setPreviewSql] = useState('')
  const [publishingId, setPublishingId] = useState<number | null>(null)
  const [deriveDimOpen, setDeriveDimOpen] = useState(false)
  const [deriveDimSource, setDeriveDimSource] = useState<SemMetric | null>(null)
  const [deriveDimForm] = Form.useForm()
  const metricType = Form.useWatch('metricType', form)
  const { rowSelection, batchDeleteToolbar } = useListBatchDelete<SemMetric>({
    onDeleteOne: (id) => semanticApi.deleteMetric(id),
    onAfter: reload,
    resetDeps: [status, typeTab, debouncedKeyword],
  })

  useEffect(() => {
    void semanticApi
      .listPublishedMetrics()
      .then((list) => setPublished(Array.isArray(list) ? list : []))
      .catch(() => setPublished([]))
    void semanticApi
      .governanceSettings()
      .then((s) => setPublishApproval(Boolean(s.metricPublishApproval)))
      .catch(() => setPublishApproval(false))
  }, [])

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
      const err =
        typeof detail.sqlPreviewError === 'string'
          ? detail.sqlPreviewError
          : null
      setPreviewSql(preview?.sql ?? err ?? JSON.stringify(detail, null, 2))
      setPreviewOpen(true)
    })
  }

  const onPublish = async (row: SemMetric) => {
    if (row.id == null) return
    setPublishingId(row.id)
    try {
      const res = await semanticApi.publishMetric(row.id)
      if (res.mode === 'APPROVAL') {
        message.success('已提交发布审批，请治理角色在「治理审批」中通过')
      } else {
        message.success('指标已发布，问数可见')
      }
      reload()
    } catch (e) {
      message.error(e instanceof Error ? e.message : '发布失败')
    } finally {
      setPublishingId(null)
    }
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
      render: (_: unknown, row: SemMetric) => {
        const st = row.status ?? 'DRAFT'
        const canPublish = st === 'DRAFT' || st === 'REJECTED'
        const pending = st === 'PENDING_APPROVAL'
        return (
          <>
            <Button size="small" onClick={() => openEdit(row)}>编辑</Button>
            <Button
              size="small"
              style={{ marginLeft: 8 }}
              onClick={() => {
                setDeriveDimSource(row)
                deriveDimForm.resetFields()
                deriveDimForm.setFieldsValue({
                  code: `${row.code}_d`,
                  name: `${row.name}（派生维度）`,
                })
                setDeriveDimOpen(true)
              }}
            >
              派生为维度
            </Button>
            {row.status === 'PUBLISHED' ? (
              <Button size="small" style={{ marginLeft: 8 }} onClick={() => showDetail(row.code)}>口径/SQL</Button>
            ) : null}
            {canPublish ? (
              <Button
                size="small"
                type="primary"
                style={{ marginLeft: 8 }}
                loading={publishingId === row.id}
                onClick={() => onPublish(row)}
              >
                {publishApproval ? '申请发布' : '发布'}
              </Button>
            ) : null}
            {pending ? (
              <Button size="small" style={{ marginLeft: 8 }} disabled>
                审批中
              </Button>
            ) : null}
            <Popconfirm title="确认删除？" onConfirm={() => semanticApi.deleteMetric(row.id!).then(reload)}>
              <Button size="small" danger style={{ marginLeft: 8 }}>删除</Button>
            </Popconfirm>
          </>
        )
      },
    },
  ]

  return (
    <>
      {publishApproval ? (
        <Alert
          type="info"
          showIcon
          style={{ marginBottom: 16 }}
          message="已开启指标发布审批"
          description={
            <>
              点击「申请发布」将进入治理审批队列，通过后问数才可见该指标。
              <Link to="/governance/approvals"> 打开治理审批</Link>
            </>
          }
        />
      ) : null}
      <div style={{ marginBottom: 16, display: 'flex', gap: 8, flexWrap: 'wrap' }}>
        <Button type="primary" onClick={() => openEdit()}>新建指标</Button>
        <Select allowClear placeholder="状态筛选" style={{ width: 160 }} value={status} onChange={setStatus}
          options={[
            { value: 'DRAFT', label: '草案' },
            { value: 'PENDING_APPROVAL', label: '审批中' },
            { value: 'PUBLISHED', label: '已发布' },
          ]} />
        <ListKeywordSearch value={keyword} onChange={setKeyword} placeholder="搜索指标 code、名称…" />
        {batchDeleteToolbar}
      </div>
      <Tabs activeKey={typeTab} onChange={setTypeTab} items={[
        { key: 'ALL', label: '全部' },
        { key: 'ATOMIC', label: '原子' },
        { key: 'DERIVED', label: '派生' },
        { key: 'COMPOSITE', label: '复合' },
      ]} />
      <Table
        rowKey="id"
        loading={loading}
        dataSource={records}
        pagination={pagination}
        rowSelection={rowSelection}
        columns={columns}
      />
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
          reload()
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
          ) : metricType === 'COMPOSITE' ? (
            <>
              <Form.Item name="expressionKind" label="表达式类型" initialValue="COMPOSE">
                <Select options={EXPRESSION_KINDS} />
              </Form.Item>
              <Form.Item
                name="expressionJson"
                label="expression_json"
                rules={[{ required: true }]}
                extra='COMPOSE: {"expr":"CASE WHEN {{metric:ap_views}} > 0 THEN {{metric:ap_clicks}}/{{metric:ap_views}} END"}；WINDOW: {"baseMetricCode":"ap_clicks","function":"avg","periods":7}'
              >
                <Input.TextArea rows={4} />
              </Form.Item>
              <Form.Item name="derivedDatasetId" label="派生数据集 ID">
                <Input type="number" />
              </Form.Item>
            </>
          ) : (
            <>
              <Form.Item name="formula" label="公式" rules={[{ required: true }]}><Input /></Form.Item>
              <Form.Item name="expressionKind" label="表达式类型" initialValue="SQL_AGG">
                <Select options={EXPRESSION_KINDS} />
              </Form.Item>
              <Form.Item name="modifierJson" label="业务限定 (JSON AnalyticsFilter 数组，原子指标可选)">
                <Input.TextArea rows={2} placeholder='[{"column":"serious_flag","op":"eq","value":"Y"}]' />
              </Form.Item>
            </>
          )}
          <Form.Item name="unitCode" label="单位 code"><Input placeholder="yuan / wan_yuan" /></Form.Item>
          <Form.Item name="description" label="口径说明"><Input.TextArea rows={3} /></Form.Item>
        </Form>
      </Modal>
      <Modal
        open={deriveDimOpen}
        title={`派生为维度（保留指标「${deriveDimSource?.name ?? ''}」）`}
        onCancel={() => setDeriveDimOpen(false)}
        onOk={async () => {
          if (!deriveDimSource?.id) return
          const values = await deriveDimForm.validateFields()
          const res = await semanticApi.deriveDimensionFromMetric(deriveDimSource.id, values)
          message.success(`已创建维度草稿「${res.dimension?.name}」`)
          setDeriveDimOpen(false)
          reload()
        }}
      >
        <Form form={deriveDimForm} layout="vertical">
          <Form.Item name="code" label="新维度 Code" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item name="name" label="新维度名称" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
        </Form>
      </Modal>
      <Modal open={previewOpen} title="指标口径 / SQL 预览" width={720} footer={null} onCancel={() => setPreviewOpen(false)}>
        <pre style={{ whiteSpace: 'pre-wrap', fontSize: 12 }}>{previewSql}</pre>
      </Modal>
    </>
  )
}