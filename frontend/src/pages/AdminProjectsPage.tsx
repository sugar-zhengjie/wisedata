import { Button, Form, Input, Modal, Space, Switch, Table, Tag, Tooltip, message } from 'antd'
import { useState } from 'react'
import { adminApi } from '../api'
import { useAsyncAction } from '../hooks/useAsyncAction'
import { usePagedList } from '../hooks/usePagedList'

export default function AdminProjectsPage() {
  const { records, loading, pagination, reload } = usePagedList((page, size) => adminApi.pageProjects({ page, size }))
  const [open, setOpen] = useState(false)
  const [form] = Form.useForm()
  const { withLoading, isLoading } = useAsyncAction()

  const setEtlAutoApprove = (id: number, etlAutoApprove: boolean) =>
    withLoading(`etl-auto-${id}`, async () => {
      await adminApi.updateProject(id, { etlAutoApprove })
      message.success(etlAutoApprove ? '已开启 ETL 自动审批并全量运行' : '已关闭，ETL 须走治理审批')
      reload()
    })

  const onCreate = () => withLoading('create', async () => {
    const v = await form.validateFields()
    await adminApi.createProject(v)
    setOpen(false)
    form.resetFields()
    reload()
  }, { successMessage: '项目已创建' })

  return (
    <div>
      <Space style={{ marginBottom: 16 }}>
        <h2 style={{ margin: 0 }}>项目管理</h2>
        <Button
          type="primary"
          onClick={() => {
            form.resetFields()
            setOpen(true)
          }}
        >
          新建项目
        </Button>
      </Space>
      <Table
        rowKey="id"
        loading={loading}
        dataSource={records}
        pagination={pagination}
        columns={[
          { title: 'ID', dataIndex: 'id', width: 70 },
          { title: '编码', dataIndex: 'code' },
          { title: '名称', dataIndex: 'name' },
          { title: '备注', dataIndex: 'remark', ellipsis: true },
          {
            title: '启用',
            dataIndex: 'enabled',
            render: (v) => (v !== false ? <Tag color="green">是</Tag> : <Tag>否</Tag>),
          },
          {
            title: 'ETL 自动审批',
            dataIndex: 'etlAutoApprove',
            width: 140,
            render: (v, row) => (
              <Tooltip title="开启：提交审批后自动通过并 FULL 运行到底；关闭：须在治理审批中人工通过后再运行">
                <Switch
                  checked={v === true}
                  loading={isLoading(`etl-auto-${row.id}`)}
                  onChange={(checked) => void setEtlAutoApprove(row.id, checked)}
                />
              </Tooltip>
            ),
          },
        ]}
      />
      <Modal
        title="新建项目"
        open={open}
        onCancel={() => setOpen(false)}
        onOk={() => onCreate()}
        confirmLoading={isLoading('create')}
      >
        <Form form={form} layout="vertical">
          <Form.Item name="code" label="项目编码" rules={[{ required: true }]}>
            <Input placeholder="小写英文，如 sales" />
          </Form.Item>
          <Form.Item name="name" label="名称" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item name="remark" label="备注">
            <Input.TextArea rows={2} />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  )
}