import { Button, Checkbox, Drawer, Form, Input, Modal, Space, Table, Tag, Tree, message } from 'antd'
import type { DataNode } from 'antd/es/tree'
import { useEffect, useMemo, useState } from 'react'
import { iamApi } from '../api'
import type { SysMenu, SysRole } from '../api/types'
import { usePagedList } from '../hooks/usePagedList'

function menusToTreeData(menus: SysMenu[]): DataNode[] {
  const byParent = new Map<number | null, SysMenu[]>()
  for (const m of menus) {
    const p = m.parentId ?? null
    if (!byParent.has(p)) byParent.set(p, [])
    byParent.get(p)!.push(m)
  }
  const walk = (parent: number | null): DataNode[] =>
    (byParent.get(parent) ?? [])
      .sort((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0))
      .map((m) => ({
        key: String(m.id),
        title: `${m.title} (${m.menuCode})`,
        children: walk(m.id ?? null),
      }))
  return walk(null)
}

export default function AdminRolesPage() {
  const { records: roles, loading, pagination, reload: reloadRoles } = usePagedList((page, size) =>
    iamApi.pageRoles({ page, size }),
  )
  const [perms, setPerms] = useState<string[]>([])
  const [flatMenus, setFlatMenus] = useState<SysMenu[]>([])
  const [open, setOpen] = useState(false)
  const [configRole, setConfigRole] = useState<SysRole | null>(null)
  const [checkedMenuIds, setCheckedMenuIds] = useState<number[]>([])
  const [checkedPerms, setCheckedPerms] = useState<string[]>([])
  const [form] = Form.useForm()

  useEffect(() => {
    void Promise.all([iamApi.listPermissions(), iamApi.listMenusFlat()])
      .then(([p, m]) => {
        setPerms(p)
        setFlatMenus(m)
      })
      .catch(() => message.error('需要平台管理员权限'))
  }, [])

  const menuTree = useMemo(() => menusToTreeData(flatMenus), [flatMenus])

  const openConfig = async (role: SysRole) => {
    if (!role.id) return
    setConfigRole(role)
    const [menuIds, rolePerms] = await Promise.all([
      iamApi.getRoleMenus(role.id),
      iamApi.getRolePermissions(role.id),
    ])
    setCheckedMenuIds(menuIds)
    setCheckedPerms(rolePerms)
  }

  const saveConfig = async () => {
    if (!configRole?.id) return
    await iamApi.setRoleMenus(configRole.id, checkedMenuIds)
    await iamApi.setRolePermissions(configRole.id, checkedPerms)
    message.success('已保存角色菜单与权限')
    setConfigRole(null)
  }

  return (
    <div>
      <Space style={{ marginBottom: 16 }}>
        <h2 style={{ margin: 0 }}>角色管理</h2>
        <Button
          type="primary"
          onClick={() => {
            form.resetFields()
            setOpen(true)
          }}
        >
          新建角色
        </Button>
      </Space>
      <Table
        rowKey="id"
        loading={loading}
        dataSource={roles}
        pagination={pagination}
        columns={[
          { title: '编码', dataIndex: 'code' },
          { title: '名称', dataIndex: 'name' },
          { title: '范围', dataIndex: 'roleScope', width: 100 },
          {
            title: '内置',
            dataIndex: 'systemBuiltin',
            width: 80,
            render: (v) => (v ? <Tag>是</Tag> : <Tag>否</Tag>),
          },
          {
            title: '操作',
            width: 200,
            render: (_, row) => (
              <Space>
                <Button size="small" onClick={() => openConfig(row)}>
                  菜单 / 权限
                </Button>
              </Space>
            ),
          },
        ]}
      />
      <Modal
        title="新建项目角色"
        open={open}
        onCancel={() => setOpen(false)}
        onOk={async () => {
          const v = await form.validateFields()
          await iamApi.createRole({
            code: v.code,
            name: v.name,
            description: v.description,
            roleScope: 'PROJECT',
          })
          setOpen(false)
          reloadRoles()
          message.success('已创建')
        }}
      >
        <Form form={form} layout="vertical">
          <Form.Item name="code" label="角色编码" rules={[{ required: true }]}>
            <Input placeholder="如 CUSTOM_ANALYST" />
          </Form.Item>
          <Form.Item name="name" label="名称" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item name="description" label="说明">
            <Input.TextArea rows={2} />
          </Form.Item>
        </Form>
      </Modal>
      <Drawer
        title={configRole ? `配置：${configRole.name}` : '角色配置'}
        width={560}
        open={!!configRole}
        onClose={() => setConfigRole(null)}
        extra={
          <Button type="primary" onClick={() => saveConfig()}>
            保存
          </Button>
        }
      >
        <h4>菜单</h4>
        <Tree
          checkable
          defaultExpandAll
          treeData={menuTree}
          checkedKeys={checkedMenuIds.map(String)}
          onCheck={(keys) => {
            const list = Array.isArray(keys) ? keys : keys.checked
            setCheckedMenuIds(list.map((k) => Number(k)))
          }}
        />
        <h4 style={{ marginTop: 24 }}>API 权限</h4>
        <Checkbox.Group
          style={{ display: 'flex', flexDirection: 'column', gap: 8 }}
          value={checkedPerms}
          onChange={(v) => setCheckedPerms(v as string[])}
          options={perms.map((p) => ({ label: p, value: p }))}
        />
      </Drawer>
    </div>
  )
}