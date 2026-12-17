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
      <h2 style={{ marginTop: 0 }}>文件卷管理</h2>
      <p style={{ color: '#666', maxWidth: 720 }}>
        把服务器上的本地目录登记为「文件卷」，扫描其中的 Word/PDF 等文件，再摄取为可向量化知识，供问数与工作台检索（具体进度见「平台作业」）。
      </p>
      <Button
        type="primary"
        onClick={() => {
          form.resetFields()
          form.setFieldsValue({ volumeType: 'FILE_SET' })
          setOpen(true)
        }}
        style={{ marginBottom: 16 }}
      >
        新建文件卷
      </Button>
      <Table
        rowKey="id"
        dataSource={data}
        columns={[
          { title: '编码', dataIndex: 'code' },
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
      <Modal open={open} onCancel={() => setOpen(false)} onOk={save} title="新建文件卷">
        <Form form={form} layout="vertical">
          <Form.Item name="code" label="编码" rules={[{ required: true }]}>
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