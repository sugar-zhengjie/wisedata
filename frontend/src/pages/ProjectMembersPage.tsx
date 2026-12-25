import { Button, Form, Modal, Select, Space, Table, message } from 'antd'
import { useEffect, useState } from 'react'
import { adminApi, iamApi } from '../api'
import type { PlatformProject, SysRole } from '../api/types'
import { usePagedList } from '../hooks/usePagedList'

export default function ProjectMembersPage() {
  const [projects, setProjects] = useState<PlatformProject[]>([])
  const [projectId, setProjectId] = useState<number>()
  const { records: members, loading, pagination, reload } = usePagedList(
    (page, size) =>
      projectId == null
        ? Promise.resolve({ total: 0, page: 1, size, records: [] as Record<string, unknown>[] })
        : adminApi.pageProjectMembers(projectId, { page, size }),
    [projectId],
  )
  const [users, setUsers] = useState<Record<string, unknown>[]>([])
  const [open, setOpen] = useState(false)
  const [form] = Form.useForm()
  const [roles, setRoles] = useState<SysRole[]>([])

  useEffect(() => {
    adminApi.listProjects().then(setProjects)
    adminApi.listUsers().then((u) => setUsers(u as unknown as Record<string, unknown>[]))
    iamApi.listRoles('PROJECT').then(setRoles).catch(() => setRoles([]))
  }, [])

  const roleOptions = roles.map((r) => ({ value: r.code, label: `${r.name} (${r.code})` }))

  return (
    <div>
      <Space style={{ marginBottom: 16 }}>
        <h2 style={{ margin: 0 }}>项目成员</h2>
        <Select
          style={{ width: 200 }}
          placeholder="选择项目"
          options={projects.map((p) => ({ value: p.id, label: `${p.name} (${p.code})` }))}
          onChange={(v) => setProjectId(v)}
        />
        <Button
          type="primary"
          disabled={!projectId}
          onClick={() => {
            form.resetFields()
            setOpen(true)
          }}
        >
          添加成员
        </Button>
      </Space>
      <Table
        rowKey="memberId"
        loading={loading}
        dataSource={projectId ? members : []}
        pagination={projectId ? pagination : false}
        columns={[
          { title: '用户', dataIndex: 'username' },
          { title: '显示名', dataIndex: 'displayName' },
          { title: '角色', dataIndex: 'roleCode' },
        ]}
      />
      <Modal title="添加成员" open={open} onCancel={() => setOpen(false)} onOk={async () => {
        const v = await form.validateFields()
        if (!projectId) return
        await adminApi.addProjectMember(projectId, v.userId, v.roleCode)
        setOpen(false)
        form.resetFields()
        reload()
        message.success('已添加')
      }}>
        <Form form={form} layout="vertical">
          <Form.Item name="userId" label="用户" rules={[{ required: true }]}>
            <Select options={users.map((u) => ({ value: u.id as number, label: String(u.username) }))} />
          </Form.Item>
          <Form.Item name="roleCode" label="角色" rules={[{ required: true }]} initialValue="VIEWER">
            <Select options={roleOptions.length ? roleOptions : [{ value: 'VIEWER', label: 'VIEWER' }]} />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  )
}