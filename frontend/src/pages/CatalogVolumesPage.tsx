import { Button, Form, Input, Modal, Table, message } from 'antd'
import { useEffect, useState } from 'react'
import { catalogApi } from '../api'
import type { CatVolume } from '../api/types'

export default function CatalogVolumesPage() {
  const [data, setData] = useState<CatVolume[]>([])
  const [open, setOpen] = useState(false)
  const [form] = Form.useForm()

  const load = () => catalogApi.listVolumes().then(setData).catch((e) => message.error(String(e)))

  useEffect(() => {
    load()
  }, [])

  const save = async () => {
    const values = await form.validateFields()
    await catalogApi.saveVolume(values)
    message.success('已保存')
    setOpen(false)
    load()
  }

  return (
    <>
      <Button
        type="primary"
        onClick={() => {
          form.resetFields()
          form.setFieldsValue({ volumeType: 'FILE_SET' })
          setOpen(true)
        }}
        style={{ marginBottom: 16 }}
      >
        新建 Volume
      </Button>
      <Table
        rowKey="id"
        dataSource={data}
        columns={[
          { title: 'Code', dataIndex: 'code' },
          { title: '名称', dataIndex: 'name' },
          { title: '类型', dataIndex: 'volumeType' },
          { title: '路径', dataIndex: 'storageUri', ellipsis: true },
          {
            title: '操作',
            render: (_, row) => (
              <>
                <Button size="small" onClick={() => catalogApi.scanVolume(row.id!).then(() => message.success('扫描完成'))}>
                  扫描
                </Button>{' '}
                <Button size="small" onClick={() => catalogApi.ingestVolume(row.id!).then(() => message.success('摄取已提交'))}>
                  摄取
                </Button>
              </>
            ),
          },
        ]}
      />
      <Modal open={open} onCancel={() => setOpen(false)} onOk={save} title="Volume">
        <Form form={form} layout="vertical">
          <Form.Item name="code" label="Code" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item name="name" label="名称" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
          <Form.Item name="volumeType" label="类型" initialValue="FILE_SET">
            <Input />
          </Form.Item>
          <Form.Item name="storageUri" label="本地目录路径" rules={[{ required: true }]}>
            <Input placeholder="e.g. C:/data/volumes/demo" />
          </Form.Item>
        </Form>
      </Modal>
    </>
  )
}