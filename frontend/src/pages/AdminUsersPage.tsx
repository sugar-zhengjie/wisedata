import { Button, Form, Input, Modal, Space, Switch, Table, Tag, message } from 'antd'
import { useEffect, useState } from 'react'
import { adminApi } from '../api'
import type { PlatformUser } from '../api/types'
import { useAsyncAction } from '../hooks/useAsyncAction'

export default function AdminUsersPage() {
  const [list, setList] = useState<PlatformUser[]>([])
  const [open, setOpen] = useState(false)
  const [form] = Form.useForm()
  const { withLoading, isLoading } = useAsyncAction()

  const load = async () => {
    setList(await adminApi.listUsers())
  }

  useEffect(() => {
    load().catch(() => message.error('需要平台管理员登录'))
  }, [])

  const onCreate = () => withLoading('create', async () => {
    const v = await form.validateFields()
    await adminApi.createUser({
      username: v.username,
      password: v.password,
      displayName: v.displayName,
      platformAdmin: v.platformAdmin,
    })
    setOpen(false)
    form.resetFields()
    await load()
  }, { successMessage: '用户已创建' })

  return (
    <div>
      <Space style={{ marginBottom: 16 }}>
        <h2 style={{ margin: 0 }}>用户管理</h2>
        <Button
          type="primary"
          onClick={() => {
            form.resetFields()
            setOpen(true)
          }}
        >
          新建用户
        </Button>
      </Space>
      <Table
        rowKey="id"
        dataSource={list}
        columns={[
          { title: 'ID', dataIndex: 'id', width: 70 },
          { title: '用户名', dataIndex: 'username' },
          { title: '显示名', dataIndex: 'displayName' },
          {
            title: '平台管理员',
            dataIndex: 'platformAdmin',
            render: (v) => (v ? <Tag color="blue">是</Tag> : <Tag>否</Tag>),
          },
          {
            title: '状态',
            dataIndex: 'enabled',
            render: (v) => (v ? <Tag color="green">启用</Tag> : <Tag color="red">停用</Tag>),
          },
        ]}
      />
      <Modal
        title="新建用户"
        open={open}
        onCancel={() => setOpen(false)}
        onOk={() => onCreate()}
        confirmLoading={isLoading('create')}
      >
        <Form form={form} layout="vertical" initialValues={{ platformAdmin: false }}>
          <Form.Item name="username" label="用户名" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item name="password" label="密码" rules={[{ required: true, min: 6 }]}>
            <Input.Password />
          </Form.Item>
          <Form.Item name="displayName" label="显示名">
            <Input />
          </Form.Item>
          <Form.Item name="platformAdmin" label="平台管理员" valuePropName="checked">
            <Switch />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  )
}