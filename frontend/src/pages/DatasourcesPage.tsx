import {
  Button,
  Form,
  Input,
  Modal,
  Popconfirm,
  Select,
  Space,
  Switch,
  Table,
  Tag,
  message,
} from 'antd'
import { useState } from 'react'
import { datasourceApi } from '../api'
import type { DatasourceRequest, DsDatasource } from '../api/types'
import { useAsyncAction } from '../hooks/useAsyncAction'
import ListKeywordSearch from '../components/ListKeywordSearch'
import { useDebouncedValue } from '../hooks/useDebouncedValue'
import { useListBatchDelete } from '../hooks/useListBatchDelete'
import { usePagedList } from '../hooks/usePagedList'

export default function DatasourcesPage() {
  const [keyword, setKeyword] = useState('')
  const debouncedKeyword = useDebouncedValue(keyword)
  const { records, loading, pagination, reload } = usePagedList(
    (page, size) => datasourceApi.page({ page, size, keyword: debouncedKeyword || undefined }),
    [debouncedKeyword],
  )
  const [open, setOpen] = useState(false)
  const [editing, setEditing] = useState<DsDatasource | null>(null)
  const [tablesOpen, setTablesOpen] = useState(false)
  const [tables, setTables] = useState<string[]>([])
  const [form] = Form.useForm<DatasourceRequest>()
  const { withLoading, isLoading } = useAsyncAction()
  const { rowSelection, batchDeleteToolbar } = useListBatchDelete<DsDatasource>({
    onDeleteOne: (id) => datasourceApi.delete(id),
    onAfter: reload,
    resetDeps: [debouncedKeyword],
  })

  const openEdit = (record?: DsDatasource) => {
    setEditing(record || null)
    form.resetFields()
    if (record) {
      form.setFieldsValue({ ...record, password: '' })
    } else {
      form.setFieldsValue({ type: 'MYSQL', enabled: true })
    }
    setOpen(true)
  }

  const onSave = () => withLoading('modal-save', async () => {
    const values = await form.validateFields()
    await datasourceApi.save(values)
    setOpen(false)
    reload()
  }, { successMessage: '保存成功' })

  const onTest = (record: DsDatasource) => withLoading(`test-${record.id}`, async () => {
    const ok = record.id
      ? (await datasourceApi.testById(record.id)).success
      : false
    message[ok ? 'success' : 'error'](ok ? '连接成功' : '连接失败')
  })

  const showTables = (id: number) => withLoading(`tables-${id}`, async () => {
    setTables(await datasourceApi.tables(id))
    setTablesOpen(true)
  })

  const onDelete = (id: number) => withLoading(`delete-${id}`, async () => {
    await datasourceApi.delete(id)
    reload()
  }, { successMessage: '删除成功' })

  return (
    <div>
      <Space style={{ marginBottom: 16 }}>
        <h2 style={{ margin: 0 }}>数据源</h2>
        <Button type="primary" onClick={() => openEdit()}>新建</Button>
        <ListKeywordSearch value={keyword} onChange={setKeyword} placeholder="搜索名称、类型…" />
        {batchDeleteToolbar}
      </Space>
      <Table
        rowKey="id"
        loading={loading}
        dataSource={records}
        pagination={pagination}
        rowSelection={rowSelection}
        columns={[
          { title: 'ID', dataIndex: 'id', width: 70 },
          { title: '名称', dataIndex: 'name' },
          { title: '类型', dataIndex: 'type', render: (v) => <Tag>{v}</Tag> },
          { title: 'JDBC URL', dataIndex: 'jdbcUrl', ellipsis: true },
          { title: '用户名', dataIndex: 'username' },
          {
            title: '启用',
            dataIndex: 'enabled',
            render: (v) => (v ? <Tag color="green">是</Tag> : <Tag>否</Tag>),
          },
          {
            title: '操作',
            width: 280,
            render: (_, record) => (
              <Space>
                <Button size="small" onClick={() => openEdit(record)}>编辑</Button>
                <Button
                  size="small"
                  loading={isLoading(`test-${record.id}`)}
                  onClick={() => onTest(record)}
                >
                  测试
                </Button>
                <Button
                  size="small"
                  loading={isLoading(`tables-${record.id}`)}
                  onClick={() => record.id && showTables(record.id)}
                >
                  表列表
                </Button>
                <Popconfirm title="确认删除?" onConfirm={() => record.id && onDelete(record.id)}>
                  <Button size="small" danger loading={isLoading(`delete-${record.id}`)}>删除</Button>
                </Popconfirm>
              </Space>
            ),
          },
        ]}
      />

      <Modal
        title={editing ? '编辑数据源' : '新建数据源'}
        open={open}
        onOk={onSave}
        confirmLoading={isLoading('modal-save')}
        onCancel={() => !isLoading('modal-save') && setOpen(false)}
        maskClosable={!isLoading('modal-save')}
        width={640}
      >
        <Form form={form} layout="vertical">
          <Form.Item name="id" hidden><Input /></Form.Item>
          <Form.Item name="name" label="名称" rules={[{ required: true }]}><Input /></Form.Item>
          <Form.Item name="type" label="类型" rules={[{ required: true }]}>
            <Select options={['MYSQL', 'PGSQL', 'DORIS'].map((v) => ({ value: v, label: v }))} />
          </Form.Item>
          <Form.Item name="jdbcUrl" label="JDBC URL" rules={[{ required: true }]}><Input /></Form.Item>
          <Form.Item name="username" label="用户名" rules={[{ required: true }]}><Input /></Form.Item>
          <Form.Item name="password" label="密码" extra={editing ? '留空则不修改' : undefined}>
            <Input.Password />
          </Form.Item>
          <Form.Item name="remark" label="备注"><Input.TextArea rows={2} /></Form.Item>
          <Form.Item name="enabled" label="启用" valuePropName="checked"><Switch /></Form.Item>
        </Form>
      </Modal>

      <Modal title="表列表" open={tablesOpen} onCancel={() => setTablesOpen(false)} footer={null}>
        <ul>{tables.map((t) => <li key={t}>{t}</li>)}</ul>
      </Modal>
    </div>
  )
}
