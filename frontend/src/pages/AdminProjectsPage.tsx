import { Button, Form, Input, Modal, Space, Table, Tag, message } from 'antd'
import { useEffect, useState } from 'react'
import { adminApi } from '../api'
import type { PlatformProject } from '../api/types'
import { useAsyncAction } from '../hooks/useAsyncAction'

export default function AdminProjectsPage() {
  const [list, setList] = useState<PlatformProject[]>([])
  const [open, setOpen] = useState(false)
  const [form] = Form.useForm()
  const { withLoading, isLoading } = useAsyncAction()

  const load = async () => {
    setList(await adminApi.listProjects())
  }

  useEffect(() => {
    load().catch(() => message.error('需要平台管理员登录'))
  }, [])

  const onCreate = () => withLoading('create', async () => {
    const v = await form.validateFields()
    await adminApi.createProject(v)
    setOpen(false)
    form.resetFields()
    await load()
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
        dataSource={list}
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