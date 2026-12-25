import { Button, Form, Input, Modal, Popconfirm, Space, Switch, Table, Tag, Typography } from 'antd'
import { useState } from 'react'
import { adminApi } from '../api'
import type { PlatformUser } from '../api/types'
import { useAsyncAction } from '../hooks/useAsyncAction'
import { useListBatchDelete } from '../hooks/useListBatchDelete'
import { usePagedList } from '../hooks/usePagedList'

const SYSTEM_ADMIN_USERNAME = 'admin'

function isSystemAdmin(user: PlatformUser) {
  return user.username?.toLowerCase() === SYSTEM_ADMIN_USERNAME
}

export default function AdminUsersPage() {
  const { records, loading, pagination, reload } = usePagedList((page, size) => adminApi.pageUsers({ page, size }))
  const [createOpen, setCreateOpen] = useState(false)
  const [editUser, setEditUser] = useState<PlatformUser | null>(null)
  const [createForm] = Form.useForm()
  const [editForm] = Form.useForm()
  const { withLoading, isLoading } = useAsyncAction()
  const { rowSelection, batchDeleteToolbar } = useListBatchDelete<PlatformUser>({
    onDeleteOne: (id) => adminApi.deleteUser(id),
    onAfter: reload,
    getCheckboxProps: (user) => ({ disabled: isSystemAdmin(user) }),
    description: (n) => `将删除 ${n} 个用户及其项目成员与 IAM 授权，且不可恢复。`,
  })

  const onCreate = () =>
    withLoading(
      'create',
      async () => {
        const v = await createForm.validateFields()
        await adminApi.createUser({
          username: v.username,
          password: v.password,
          displayName: v.displayName,
          platformAdmin: v.platformAdmin,
        })
        setCreateOpen(false)
        createForm.resetFields()
        reload()
      },
      { successMessage: '用户已创建' },
    )

  const openEdit = (user: PlatformUser) => {
    setEditUser(user)
    editForm.setFieldsValue({
      displayName: user.displayName,
      platformAdmin: user.platformAdmin,
      enabled: user.enabled !== false,
      password: '',
    })
  }

  const onUpdate = () =>
    withLoading(
      'update',
      async () => {
        if (!editUser?.id) return
        const v = await editForm.validateFields()
        await adminApi.updateUser(editUser.id, {
          displayName: v.displayName,
          platformAdmin: v.platformAdmin,
          enabled: v.enabled,
          password: v.password?.trim() || undefined,
        })
        setEditUser(null)
        reload()
      },
      { successMessage: '已保存' },
    )

  const onDelete = (user: PlatformUser) =>
    withLoading(
      `delete-${user.id}`,
      async () => {
        if (!user.id) return
        await adminApi.deleteUser(user.id)
        reload()
      },
      { successMessage: '用户及关联权限已删除' },
    )

  return (
    <div>
      <Space style={{ marginBottom: 16 }}>
        <h2 style={{ margin: 0 }}>用户管理</h2>
        <Button
          type="primary"
          onClick={() => {
            createForm.resetFields()
            setCreateOpen(true)
          }}
        >
          新建用户
        </Button>
        {batchDeleteToolbar}
      </Space>
      <p style={{ color: '#666', marginTop: 0 }}>
        删除用户将同时移除其「项目成员」与「人员授权」记录；历史报表等仅保留 user_id 快照，不再关联登录账号。
      </p>
      <Table
        rowKey="id"
        loading={loading}
        dataSource={records}
        pagination={pagination}
        rowSelection={rowSelection}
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
            render: (v) => (v !== false ? <Tag color="green">启用</Tag> : <Tag color="red">停用</Tag>),
          },
          {
            title: '操作',
            width: 180,
            render: (_, row) => (
              <Space>
                <Button size="small" onClick={() => openEdit(row)}>
                  编辑
                </Button>
                {isSystemAdmin(row) ? (
                  <Tag color="gold">系统账号</Tag>
                ) : (
                  <Popconfirm
                    title="确定删除该用户？"
                    description="将删除其全部项目成员与 IAM 授权，且不可恢复。"
                    onConfirm={() => onDelete(row)}
                  >
                    <Button size="small" danger loading={isLoading(`delete-${row.id}`)}>
                      删除
                    </Button>
                  </Popconfirm>
                )}
              </Space>
            ),
          },
        ]}
      />
      <Modal
        title="新建用户"
        open={createOpen}
        onCancel={() => setCreateOpen(false)}
        onOk={() => onCreate()}
        confirmLoading={isLoading('create')}
      >
        <Form form={createForm} layout="vertical" initialValues={{ platformAdmin: false }}>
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
      <Modal
        title={editUser ? `编辑用户：${editUser.username}` : '编辑用户'}
        open={!!editUser}
        onCancel={() => setEditUser(null)}
        onOk={() => onUpdate()}
        confirmLoading={isLoading('update')}
      >
        <Form form={editForm} layout="vertical">
          {editUser && isSystemAdmin(editUser) ? (
            <Typography.Paragraph type="secondary">
              系统最高权限账号：仅可修改显示名与登录密码，不可停用、不可取消管理员、不可删除。
            </Typography.Paragraph>
          ) : null}
          <Form.Item name="displayName" label="显示名">
            <Input />
          </Form.Item>
          {editUser && isSystemAdmin(editUser) ? null : (
            <>
              <Form.Item name="platformAdmin" label="平台管理员" valuePropName="checked">
                <Switch />
              </Form.Item>
              <Form.Item name="enabled" label="启用" valuePropName="checked">
                <Switch />
              </Form.Item>
            </>
          )}
          <Form.Item name="password" label="新密码（留空则不修改）" rules={[{ min: 6 }]}>
            <Input.Password autoComplete="new-password" />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  )
}