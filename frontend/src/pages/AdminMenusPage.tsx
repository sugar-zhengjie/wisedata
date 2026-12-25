import { Button, Form, Input, InputNumber, Modal, Select, Space, Switch, Table, message } from 'antd'
import { useState } from 'react'
import { iamApi } from '../api'
import type { SysMenu } from '../api/types'
import { usePagedList } from '../hooks/usePagedList'

export default function AdminMenusPage() {
  const { records, loading, pagination, reload } = usePagedList((page, size) => iamApi.pageMenusFlat({ page, size }))
  const [open, setOpen] = useState(false)
  const [editing, setEditing] = useState<SysMenu | null>(null)
  const [form] = Form.useForm()

  const openEdit = (row?: SysMenu) => {
    setEditing(row ?? null)
    form.setFieldsValue(
      row ?? {
        menuType: 'ITEM',
        sortOrder: 0,
        visible: true,
      },
    )
    setOpen(true)
  }

  return (
    <div>
      <Space style={{ marginBottom: 16 }}>
        <h2 style={{ margin: 0 }}>菜单管理</h2>
        <Button type="primary" onClick={() => openEdit()}>
          新建菜单
        </Button>
      </Space>
      <Table
        rowKey="id"
        loading={loading}
        dataSource={records}
        pagination={pagination}
        columns={[
          { title: 'ID', dataIndex: 'id', width: 70 },
          { title: '编码', dataIndex: 'menuCode' },
          { title: '标题', dataIndex: 'title' },
          { title: '路径', dataIndex: 'path' },
          { title: '类型', dataIndex: 'menuType', width: 80 },
          { title: '排序', dataIndex: 'sortOrder', width: 70 },
          {
            title: '可见',
            dataIndex: 'visible',
            width: 70,
            render: (v) => (v ? '是' : '否'),
          },
          {
            title: '操作',
            width: 100,
            render: (_, row) => (
              <Button size="small" onClick={() => openEdit(row)}>
                编辑
              </Button>
            ),
          },
        ]}
      />
      <Modal
        title={editing ? '编辑菜单' : '新建菜单'}
        open={open}
        onCancel={() => setOpen(false)}
        onOk={async () => {
          const v = await form.validateFields()
          if (editing?.id) {
            await iamApi.updateMenu(editing.id, v)
          } else {
            await iamApi.createMenu(v)
          }
          setOpen(false)
          reload()
          message.success('已保存')
        }}
      >
        <Form form={form} layout="vertical">
          {!editing ? (
            <Form.Item name="menuCode" label="菜单编码" rules={[{ required: true }]}>
              <Input />
            </Form.Item>
          ) : null}
          <Form.Item name="title" label="标题" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item name="path" label="路由路径">
            <Input placeholder="/datasets" />
          </Form.Item>
          <Form.Item name="icon" label="图标名">
            <Input placeholder="TableOutlined" />
          </Form.Item>
          <Form.Item name="menuType" label="类型">
            <Select options={[
              { value: 'GROUP', label: '分组' },
              { value: 'ITEM', label: '菜单项' },
            ]} />
          </Form.Item>
          <Form.Item name="parentId" label="父菜单 ID">
            <InputNumber style={{ width: '100%' }} />
          </Form.Item>
          <Form.Item name="sortOrder" label="排序">
            <InputNumber style={{ width: '100%' }} />
          </Form.Item>
          <Form.Item name="visible" label="可见" valuePropName="checked">
            <Switch />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  )
}