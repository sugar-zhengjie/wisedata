import { Button, Form, Input, InputNumber, Modal, Popconfirm, Select, Table, Tag } from 'antd'
import { useEffect, useState } from 'react'
import RowPolicyPanel from '../components/bi/RowPolicyPanel'
import { datasetApi, semanticApi } from '../api'
import type { DsDataset, SemBinding } from '../api/types'
import { useListBatchDelete } from '../hooks/useListBatchDelete'
import { usePagedList } from '../hooks/usePagedList'

export default function SemanticBindingsPage() {
  const [filterDs, setFilterDs] = useState<number | undefined>()
  const { records, loading, pagination, reload } = usePagedList(
    (page, size) => semanticApi.pageBindings({ page, size, datasetId: filterDs }),
    [filterDs],
  )
  const [datasets, setDatasets] = useState<DsDataset[]>([])
  const [open, setOpen] = useState(false)
  const [form] = Form.useForm()

  useEffect(() => {
    datasetApi.listWarehouse().then(setDatasets)
  }, [])

  const { rowSelection, batchDeleteToolbar } = useListBatchDelete<SemBinding>({
    onDeleteOne: (id) => semanticApi.deleteBinding(id),
    onAfter: reload,
    resetDeps: [filterDs],
  })

  return (
    <>
      <div style={{ marginBottom: 16, display: 'flex', gap: 8, flexWrap: 'wrap' }}>
        <Button type="primary" onClick={() => { form.resetFields(); setOpen(true) }}>
          新建绑定（人工）
        </Button>
        {batchDeleteToolbar}
        <Select
          allowClear
          placeholder="按数据集筛选"
          style={{ width: 220 }}
          value={filterDs}
          onChange={setFilterDs}
          options={datasets.map((d) => ({ value: d.id!, label: `${d.name} (#${d.id})` }))}
        />
      </div>
      <Table
        rowKey="id"
        loading={loading}
        dataSource={records}
        pagination={pagination}
        rowSelection={rowSelection}
        columns={[
          { title: 'ID', dataIndex: 'id' },
          { title: '逻辑类型', dataIndex: 'logicalType' },
          { title: '逻辑ID', dataIndex: 'logicalId' },
          { title: '数据集', dataIndex: 'datasetId' },
          { title: '列', dataIndex: 'columnName' },
          { title: '状态', dataIndex: 'status' },
          {
            title: '来源',
            dataIndex: 'origin',
            render: (v) => (v === 'AUTO' ? <Tag color="orange">自动</Tag> : <Tag>人工</Tag>),
          },
          {
            title: '操作',
            render: (_, row) => (
              <Popconfirm title="删除绑定？" onConfirm={() => semanticApi.deleteBinding(row.id!).then(reload)}>
                <Button size="small" danger>删除</Button>
              </Popconfirm>
            ),
          },
        ]}
      />
      <Modal
        open={open}
        title="物理绑定"
        onCancel={() => setOpen(false)}
        onOk={async () => {
          await semanticApi.saveBinding(await form.validateFields())
          setOpen(false)
          reload()
        }}
      >
        <Form form={form} layout="vertical" initialValues={{ logicalType: 'METRIC', status: 'DRAFT', origin: 'MANUAL' }}>
          <Form.Item name="logicalType" label="逻辑类型" rules={[{ required: true }]}>
            <Select options={[{ value: 'METRIC', label: 'METRIC' }, { value: 'DIMENSION', label: 'DIMENSION' }]} />
          </Form.Item>
          <Form.Item name="logicalId" label="指标/维度 ID" rules={[{ required: true }]}>
            <InputNumber style={{ width: '100%' }} />
          </Form.Item>
          <Form.Item name="datasetId" label="数据集 ID" rules={[{ required: true }]}>
            <InputNumber style={{ width: '100%' }} />
          </Form.Item>
          <Form.Item name="columnName" label="列名" rules={[{ required: true }]}>
            <Input />
          </Form.Item>
        </Form>
      </Modal>
      <RowPolicyPanel />
    </>
  )
}