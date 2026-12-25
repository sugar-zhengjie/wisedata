import { Button, Form, Input, Modal, Popconfirm, Select, Table, Tag, message } from 'antd'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { semanticApi } from '../api'
import type { MetricDeriveTemplate, SemDimension } from '../api/types'
import ListKeywordSearch from '../components/ListKeywordSearch'
import { useDebouncedValue } from '../hooks/useDebouncedValue'
import { useListBatchDelete } from '../hooks/useListBatchDelete'
import { usePagedList } from '../hooks/usePagedList'

export default function SemanticDimensionsPage() {
  const [status, setStatus] = useState<string | undefined>()
  const [keyword, setKeyword] = useState('')
  const debouncedKeyword = useDebouncedValue(keyword)
  const { records, loading, pagination, reload } = usePagedList(
    (page, size) =>
      semanticApi.pageDimensions({ page, size, status, keyword: debouncedKeyword || undefined }),
    [status, debouncedKeyword],
  )
  const [open, setOpen] = useState(false)
  const [editing, setEditing] = useState<SemDimension | null>(null)
  const [form] = Form.useForm()
  const [deriveOpen, setDeriveOpen] = useState(false)
  const [deriveSource, setDeriveSource] = useState<SemDimension | null>(null)
  const [deriveForm] = Form.useForm()

  const originTag = (v?: string) => {
    if (v === 'AUTO') return <Tag color="orange">自动</Tag>
    if (v === 'DERIVED') return <Tag color="purple">派生</Tag>
    return <Tag>人工</Tag>
  }

  const openDerive = (row: SemDimension) => {
    setDeriveSource(row)
    deriveForm.resetFields()
    deriveForm.setFieldsValue({
      template: 'FLAG_COUNT_DISTINCT' as MetricDeriveTemplate,
      grainColumn: 'patient_id',
      flagValue: 'Y',
      code: `${row.code}_m`,
      name: `${row.name}（派生指标）`,
    })
    setDeriveOpen(true)
  }

  const openEdit = (row?: SemDimension) => {
    setEditing(row ?? null)
    form.resetFields()
    if (row) {
      form.setFieldsValue(row)
    } else {
      form.setFieldsValue({ origin: 'MANUAL', status: 'DRAFT' })
    }
    setOpen(true)
  }

  const { rowSelection, batchDeleteToolbar } = useListBatchDelete<SemDimension>({
    onDeleteOne: (id) => semanticApi.deleteDimension(id),
    onAfter: reload,
    resetDeps: [status, debouncedKeyword],
  })

  return (
    <>
      <div style={{ marginBottom: 16, display: 'flex', gap: 8, flexWrap: 'wrap' }}>
        <Button type="primary" onClick={() => openEdit()}>
          新建维度（人工）
        </Button>
        {batchDeleteToolbar}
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
        <ListKeywordSearch value={keyword} onChange={setKeyword} placeholder="搜索 code、名称…" />
      </div>
      <Table
        rowKey="id"
        loading={loading}
        dataSource={records}
        pagination={pagination}
        rowSelection={rowSelection}
        columns={[
          { title: 'Code', dataIndex: 'code' },
          { title: '名称', dataIndex: 'name' },
          { title: '状态', dataIndex: 'status' },
          {
            title: '来源',
            dataIndex: 'origin',
            render: (v) => originTag(v),
          },
          {
            title: '置信度',
            dataIndex: 'confidence',
            render: (v) => (v != null ? `${(Number(v) * 100).toFixed(0)}%` : '—'),
          },
          { title: '数据集', dataIndex: 'sourceDatasetId' },
          {
            title: '操作',
            render: (_, row) => (
              <>
                <Button size="small" onClick={() => openEdit(row)}>
                  编辑
                </Button>
                <Button size="small" style={{ marginLeft: 8 }} onClick={() => openDerive(row)}>
                  派生为指标
                </Button>
                <Button
                  size="small"
                  style={{ marginLeft: 8 }}
                  onClick={() => semanticApi.submitDimension(row.id!).then(() => message.success('已提交审批'))}
                >
                  提交治理
                </Button>
                <Popconfirm title="确认删除？" onConfirm={() => semanticApi.deleteDimension(row.id!).then(reload)}>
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
        title={editing ? '编辑维度' : '新建维度'}
        onCancel={() => setOpen(false)}
        onOk={async () => {
          const values = await form.validateFields()
          await semanticApi.saveDimension({ ...editing, ...values, id: editing?.id, origin: 'MANUAL' })
          setOpen(false)
          reload()
        }}
      >
        <Form form={form} layout="vertical">
          <Form.Item name="code" label="Code" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item name="name" label="名称" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item name="description" label="说明">
            <Input.TextArea rows={3} />
          </Form.Item>
        </Form>
      </Modal>
      <Modal
        open={deriveOpen}
        title={`派生为指标（保留维度「${deriveSource?.name ?? ''}」）`}
        onCancel={() => setDeriveOpen(false)}
        onOk={async () => {
          if (!deriveSource?.id) return
          const values = await deriveForm.validateFields()
          const res = await semanticApi.deriveMetricFromDimension(deriveSource.id, values)
          message.success(
            <>
              已创建指标草稿「{res.metric?.name}」，请至{' '}
              <Link to="/semantic/metrics" onClick={() => setDeriveOpen(false)}>
                指标维护
              </Link>{' '}
              核对并发布
            </>,
          )
          setDeriveOpen(false)
          reload()
        }}
      >
        <Form form={deriveForm} layout="vertical">
          <Form.Item name="template" label="派生模板" rules={[{ required: true }]}>
            <Select
              options={[
                { value: 'FLAG_COUNT_DISTINCT', label: '标志列 + 受试者去重计数（如 SAE）' },
                { value: 'FLAG_COUNT_ROWS', label: '标志列 + 行数计数' },
                { value: 'NUMERIC_SUM', label: '数值列求和 SUM' },
                { value: 'NUMERIC_COUNT_DISTINCT', label: '列值去重计数' },
              ]}
            />
          </Form.Item>
          <Form.Item name="code" label="新指标 Code" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item name="name" label="新指标名称" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item noStyle shouldUpdate={(p, c) => p.template !== c.template}>
            {() => {
              const t = deriveForm.getFieldValue('template') as MetricDeriveTemplate
              if (t === 'FLAG_COUNT_DISTINCT' || t === 'FLAG_COUNT_ROWS') {
                return (
                  <>
                    <Form.Item name="grainColumn" label="去重主键列（仅 DISTINCT 模板）">
                      <Input placeholder="patient_id" />
                    </Form.Item>
                    <Form.Item name="flagValue" label="标志取值">
                      <Input placeholder="Y" />
                    </Form.Item>
                    <Form.Item name="flagColumn" label="标志列（默认使用维度绑定列）">
                      <Input placeholder="serious_flag" />
                    </Form.Item>
                  </>
                )
              }
              return (
                <Form.Item name="flagColumn" label="列名（默认使用维度绑定列）">
                  <Input />
                </Form.Item>
              )
            }}
          </Form.Item>
        </Form>
      </Modal>
    </>
  )
}