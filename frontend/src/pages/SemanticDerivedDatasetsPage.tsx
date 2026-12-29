import { Button, Form, Input, Modal, Popconfirm, Select, Table, message } from 'antd'
import { useState } from 'react'
import { semanticApi } from '../api'
import type { SemDerivedDataset } from '../api/types'
import ListKeywordSearch from '../components/ListKeywordSearch'
import { useDebouncedValue } from '../hooks/useDebouncedValue'
import { usePagedList } from '../hooks/usePagedList'

export default function SemanticDerivedDatasetsPage() {
  const [status, setStatus] = useState<string | undefined>()
  const [keyword, setKeyword] = useState('')
  const debouncedKeyword = useDebouncedValue(keyword)
  const { records, loading, pagination, reload } = usePagedList(
    (page, size) =>
      semanticApi.pageDerivedDatasets({
        page,
        size,
        status,
        keyword: debouncedKeyword || undefined,
      }),
    [status, debouncedKeyword],
  )
  const [open, setOpen] = useState(false)
  const [editing, setEditing] = useState<SemDerivedDataset | null>(null)
  const [form] = Form.useForm()

  const openEdit = (row?: SemDerivedDataset) => {
    setEditing(row ?? null)
    form.resetFields()
    if (row) form.setFieldsValue(row)
    setOpen(true)
  }

  const onSave = async () => {
    const values = await form.validateFields()
    await semanticApi.saveDerivedDataset(values)
    message.success('已保存派生数据集草案')
    setOpen(false)
    reload()
  }

  const columns = [
    { title: 'Code', dataIndex: 'code' },
    { title: '名称', dataIndex: 'name' },
    { title: '类型', dataIndex: 'definitionKind' },
    { title: '物化数据集', dataIndex: 'materializedDatasetId' },
    { title: '状态', dataIndex: 'status' },
    {
      title: '操作',
      render: (_: unknown, row: SemDerivedDataset) => (
        <>
          <Button type="link" onClick={() => openEdit(row)}>
            编辑
          </Button>
          {row.id != null && row.status === 'DRAFT' && (
            <Button
              type="link"
              onClick={() =>
                void semanticApi.publishDerivedDataset(row.id!).then(() => {
                  message.success('已发布')
                  reload()
                })
              }
            >
              发布
            </Button>
          )}
          {row.id != null && (
            <Popconfirm title="删除？" onConfirm={() => void semanticApi.deleteDerivedDataset(row.id!).then(reload)}>
              <Button type="link" danger>
                删除
              </Button>
            </Popconfirm>
          )}
        </>
      ),
    },
  ]

  return (
    <div>
      <h2>派生数据集（OSI 模型）</h2>
      <div style={{ marginBottom: 12, display: 'flex', gap: 8, flexWrap: 'wrap' }}>
        <Select
          allowClear
          placeholder="状态"
          style={{ width: 140 }}
          value={status}
          onChange={setStatus}
          options={[
            { value: 'DRAFT', label: '草稿' },
            { value: 'PUBLISHED', label: '已发布' },
          ]}
        />
        <ListKeywordSearch value={keyword} onChange={setKeyword} />
        <Button type="primary" onClick={() => openEdit()}>
          新建
        </Button>
        <Button
          onClick={() =>
            void semanticApi.validateModel({ scope: 'all' }).then((r) => {
              message.info(`校验 ${String(r.status)}，问题数 ${String((r.issues as unknown[])?.length ?? 0)}`)
            })
          }
        >
          校验模型
        </Button>
      </div>
      <Table rowKey="id" loading={loading} columns={columns} dataSource={records} pagination={pagination} />
      <Modal title={editing ? '编辑派生数据集' : '新建派生数据集'} open={open} onOk={() => void onSave()} onCancel={() => setOpen(false)} width={720}>
        <Form form={form} layout="vertical">
          {editing?.id != null && <Form.Item name="id" hidden />}
          <Form.Item name="code" label="Code" rules={[{ required: true }]}>
            <Input disabled={!!editing?.id} />
          </Form.Item>
          <Form.Item name="name" label="名称" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item name="definitionKind" label="定义类型" initialValue="STRUCTURED_ETL">
            <Select
              options={[
                { value: 'STRUCTURED_ETL', label: 'ETL 结构化' },
                { value: 'ASK_SNAPSHOT', label: '问数快照' },
                { value: 'COMPILED_SQL', label: '编译 SQL' },
              ]}
            />
          </Form.Item>
          <Form.Item name="materializedDatasetId" label="物化数据集 ID">
            <Input type="number" />
          </Form.Item>
          <Form.Item name="definitionJson" label="definition_json">
            <Input.TextArea rows={8} placeholder='{"groupBy":[],"aggregates":[]}' />
          </Form.Item>
          <Form.Item name="sourceRefsJson" label="source_refs_json">
            <Input.TextArea rows={3} />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  )
}