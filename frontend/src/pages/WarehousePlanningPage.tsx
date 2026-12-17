import { Button, Form, Input, Modal, Popconfirm, Table, Tag, Typography, message } from 'antd'
import { useEffect, useState } from 'react'
import { warehouseApi } from '../api'
import type { DwBusinessProcess, DwDataDomain } from '../api/types'

export default function WarehousePlanningPage() {
  const [domains, setDomains] = useState<DwDataDomain[]>([])
  const [matrix, setMatrix] = useState<{ layers?: string[]; rows?: Record<string, unknown>[]; gaps?: string[] }>({})
  const [domainOpen, setDomainOpen] = useState(false)
  const [domainForm] = Form.useForm()

  const load = () => {
    void warehouseApi.listDomains().then(setDomains)
    void warehouseApi.planningMatrix().then(setMatrix)
  }

  useEffect(() => {
    load()
  }, [])

  return (
    <div>
      <Typography.Title level={4}>数仓规划</Typography.Title>
      <Typography.Paragraph type="secondary">数据域 × 分层覆盖矩阵；缺口会提示缺少 DWD/DWS。</Typography.Paragraph>
      <Button type="primary" style={{ marginBottom: 12 }} onClick={() => { domainForm.resetFields(); setDomainOpen(true) }}>
        新建数据域
      </Button>
      {matrix.gaps?.length ? (
        <Button onClick={() => message.info(matrix.gaps!.join('；'))}>查看缺口 ({matrix.gaps.length})</Button>
      ) : null}
      <Table
        style={{ marginTop: 16 }}
        rowKey="domainCode"
        dataSource={matrix.rows ?? []}
        pagination={false}
        columns={[
          { title: '数据域', dataIndex: 'domainName' },
          ...(matrix.layers ?? []).map((layer) => ({
            title: layer,
            render: (_: unknown, row: Record<string, unknown>) => {
              const layers = row.layers as Record<string, boolean> | undefined
              return layers?.[layer] ? <Tag color="green">有</Tag> : <Tag>无</Tag>
            },
          })),
        ]}
      />
      <Table
        style={{ marginTop: 24 }}
        rowKey="id"
        dataSource={domains}
        title={() => '数据域列表'}
        columns={[
          { title: 'Code', dataIndex: 'code' },
          { title: '名称', dataIndex: 'name' },
          { title: '负责人', dataIndex: 'owner' },
          {
            title: '',
            render: (_, row) => (
              <Popconfirm title="删除？" onConfirm={() => warehouseApi.deleteDomain(row.id!).then(load)}>
                <Button size="small" danger>删除</Button>
              </Popconfirm>
            ),
          },
        ]}
      />
      <Modal
        open={domainOpen}
        title="数据域"
        onCancel={() => setDomainOpen(false)}
        onOk={async () => {
          const values = await domainForm.validateFields()
          await warehouseApi.saveDomain(values as DwDataDomain)
          setDomainOpen(false)
          load()
        }}
      >
        <Form form={domainForm} layout="vertical">
          <Form.Item name="code" label="Code" rules={[{ required: true }]}><Input /></Form.Item>
          <Form.Item name="name" label="名称" rules={[{ required: true }]}><Input /></Form.Item>
          <Form.Item name="owner" label="负责人"><Input /></Form.Item>
          <Form.Item name="description" label="说明"><Input.TextArea rows={2} /></Form.Item>
        </Form>
      </Modal>
    </div>
  )
}