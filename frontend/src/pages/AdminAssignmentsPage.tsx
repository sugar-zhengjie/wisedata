import { Button, Form, Modal, Select, Space, Table, message } from 'antd'
import { useEffect, useState } from 'react'
import { adminApi, iamApi } from '../api'
import type { IamAssignment, PlatformProject, PlatformUser, SysRole } from '../api/types'
import { useListBatchDelete } from '../hooks/useListBatchDelete'

export default function AdminAssignmentsPage() {
  const [rows, setRows] = useState<IamAssignment[]>([])
  const [users, setUsers] = useState<PlatformUser[]>([])
  const [projects, setProjects] = useState<PlatformProject[]>([])
  const [roles, setRoles] = useState<SysRole[]>([])
  const [open, setOpen] = useState(false)
  const [form] = Form.useForm()
  const [filterUser, setFilterUser] = useState<number>()
  const [filterProject, setFilterProject] = useState<number>()

  const load = async () => {
    setRows(await iamApi.listAssignments({
      userId: filterUser,
      projectId: filterProject,
    }))
  }

  useEffect(() => {
    adminApi.listUsers().then(setUsers)
    adminApi.listProjects().then(setProjects)
    iamApi.listRoles().then(setRoles)
  }, [])

  useEffect(() => {
    load().catch(() => message.error('加载失败'))
  }, [filterUser, filterProject])

  const userMap = Object.fromEntries(users.map((u) => [u.id, u.username]))
  const projectMap = Object.fromEntries(projects.map((p) => [p.id, p.name]))

  const { rowSelection, batchDeleteToolbar } = useListBatchDelete<IamAssignment>({
    onDeleteOne: (id) => iamApi.removeAssignment(id),
    onAfter: load,
    resetDeps: [filterUser, filterProject],
    label: '批量移除',
    title: '批量移除所选授权？',
  })

  return (
    <div>
      <Space style={{ marginBottom: 16 }} wrap>
        <h2 style={{ margin: 0 }}>人员授权</h2>
        <Select
          allowClear
          placeholder="筛选用户"
          style={{ width: 160 }}
          options={users.map((u) => ({ value: u.id, label: u.username }))}
          onChange={(v) => setFilterUser(v)}
        />
        <Select
          allowClear
          placeholder="筛选项目"
          style={{ width: 180 }}
          options={projects.map((p) => ({ value: p.id, label: p.name }))}
          onChange={(v) => setFilterProject(v)}
        />
        <Button
          type="primary"
          onClick={() => {
            form.resetFields()
            setOpen(true)
          }}
        >
          分配角色
        </Button>
        {batchDeleteToolbar}
      </Space>
      <p style={{ color: '#666', marginTop: 0 }}>
        项目内主角色仍在「项目成员」中维护；此处用于追加平台级角色或同项目叠加角色。
      </p>
      <Table
        rowKey="id"
        dataSource={rows}
        rowSelection={rowSelection}
        columns={[
          { title: '用户', dataIndex: 'userId', render: (id) => userMap[id] ?? id },
          {
            title: '项目',
            dataIndex: 'projectId',
            render: (id) => (id ? projectMap[id] ?? id : <span>平台级</span>),
          },
          { title: '角色', dataIndex: 'roleCode' },
          { title: '角色名', dataIndex: 'roleName' },
          {
            title: '操作',
            width: 100,
            render: (_, row) => (
              <Button
                danger
                size="small"
                onClick={async () => {
                  await iamApi.removeAssignment(row.id)
                  await load()
                  message.success('已移除')
                }}
              >
                移除
              </Button>
            ),
          },
        ]}
      />
      <Modal
        title="分配角色"
        open={open}
        onCancel={() => setOpen(false)}
        onOk={async () => {
          const v = await form.validateFields()
          const role = roles.find((r) => r.id === v.roleId)
          const projectId =
            role?.roleScope === 'PLATFORM' ? undefined : v.projectId
          await iamApi.assign({
            userId: v.userId,
            roleId: v.roleId,
            projectId,
          })
          setOpen(false)
          await load()
          message.success('已分配')
        }}
      >
        <Form form={form} layout="vertical">
          <Form.Item name="userId" label="用户" rules={[{ required: true }]}>
            <Select options={users.map((u) => ({ value: u.id, label: u.username }))} />
          </Form.Item>
          <Form.Item name="roleId" label="角色" rules={[{ required: true }]}>
            <Select
              options={roles.map((r) => ({
                value: r.id,
                label: `${r.name} (${r.code}) [${r.roleScope}]`,
              }))}
            />
          </Form.Item>
          <Form.Item name="projectId" label="项目（项目角色必选）">
            <Select
              allowClear
              options={projects.map((p) => ({ value: p.id, label: p.name }))}
            />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  )
}