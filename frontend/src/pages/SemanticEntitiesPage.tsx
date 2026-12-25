import { Button, Form, Input, Modal, Popconfirm, Space, Table, Tag } from 'antd'
import { useState } from 'react'
import { semanticApi } from '../api'
import type { SemEntity } from '../api/types'
import { useListBatchDelete } from '../hooks/useListBatchDelete'
import { usePagedList } from '../hooks/usePagedList'

export default function SemanticEntitiesPage() {
  const { records, loading, pagination, reload, page, size } = usePagedList((page, size) =>
    semanticApi.pageEntities({ page, size }),
  )
  const [open, setOpen] = useState(false)
  const [editing, setEditing] = useState<SemEntity | null>(null)
  const [form] = Form.useForm()
  const { rowSelection, batchDeleteToolbar } = useListBatchDelete<SemEntity>({
    onDeleteOne: (id) => semanticApi.deleteEntity(id),
    onAfter: reload,
    resetDeps: [page, size],
  })

  return (
    <>
      <Space style={{ marginBottom: 16 }}>
        <Button type="primary" onClick={() => { setEditing(null); form.resetFields(); setOpen(true) }}>
          新建实体（人工）
        </Button>
        {batchDeleteToolbar}
      </Space>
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
            render: (v) => (v === 'AUTO' ? <Tag color="orange">自动</Tag> : <Tag>人工</Tag>),
          },
          { title: '数据集', dataIndex: 'sourceDatasetId' },
          { title: '描述', dataIndex: 'description', ellipsis: true },
          {
            title: '操作',
            render: (_, row) => (
              <>
                <Button
                  size="small"
                  onClick={() => {
                    setEditing(row)
                    form.resetFields()
                    form.setFieldsValue(row)
                    setOpen(true)
                  }}
                >
                  编辑
                </Button>
                <Popconfirm title="删除？" onConfirm={() => semanticApi.deleteEntity(row.id!).then(reload)}>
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
        title={editing ? '编辑实体' : '新建实体'}
        onCancel={() => setOpen(false)}
        onOk={async () => {
          await semanticApi.saveEntity({ ...editing, ...(await form.validateFields()), origin: 'MANUAL' })
          setOpen(false)
          reload()
        }}
      >
        <Form form={form} layout="vertical">
          <Form.Item name="code" label="Code" rules={[{ required: true }]}><Input /></Form.Item>
          <Form.Item name="name" label="名称" rules={[{ required: true }]}><Input /></Form.Item>
          <Form.Item name="description" label="描述"><Input.TextArea rows={3} /></Form.Item>
        </Form>
      </Modal>
    </>
  )
}