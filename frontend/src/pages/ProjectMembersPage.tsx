import { Button, Form, Modal, Select, Space, Table, message } from 'antd'
import { useEffect, useState } from 'react'
import { adminApi } from '../api'
import type { PlatformProject } from '../api/types'

const ROLES = ['OWNER', 'DEVELOPER', 'APPROVER', 'ANALYST', 'VIEWER'].map((r) => ({ value: r, label: r }))

export default function ProjectMembersPage() {
  const [projects, setProjects] = useState<PlatformProject[]>([])
  const [projectId, setProjectId] = useState<number>()
  const [members, setMembers] = useState<Record<string, unknown>[]>([])
  const [users, setUsers] = useState<Record<string, unknown>[]>([])
  const [open, setOpen] = useState(false)
  const [form] = Form.useForm()

  const loadMembers = (pid: number) => adminApi.listProjectMembers(pid).then(setMembers)

  useEffect(() => {
    adminApi.listProjects().then(setProjects)
    adminApi.listUsers().then((u) => setUsers(u as unknown as Record<string, unknown>[]))
  }, [])

  useEffect(() => {
    if (projectId) loadMembers(projectId).catch(() => message.error('加载成员失败'))
  }, [projectId])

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
        dataSource={members}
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
        await loadMembers(projectId)
        message.success('已添加')
      }}>
        <Form form={form} layout="vertical">
          <Form.Item name="userId" label="用户" rules={[{ required: true }]}>
            <Select options={users.map((u) => ({ value: u.id as number, label: String(u.username) }))} />
          </Form.Item>
          <Form.Item name="roleCode" label="角色" rules={[{ required: true }]} initialValue="VIEWER">
            <Select options={ROLES} />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  )
}