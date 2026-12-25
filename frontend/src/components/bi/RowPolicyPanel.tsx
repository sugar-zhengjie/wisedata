import { Button, Form, Input, Popconfirm, Select, Table, Tabs } from 'antd'
import { useEffect, useState } from 'react'
import { biApi, datasetApi } from '../../api'
import type { BiMandatoryFilter, BiRowPolicy, DsDataset, DsDatasetColumn } from '../../api/types'
import { useListBatchDelete } from '../../hooks/useListBatchDelete'

const ROLES = ['OWNER', 'DEVELOPER', 'APPROVER', 'ANALYST', 'VIEWER']
const OPS = ['eq', 'ne', 'gt', 'gte', 'lt', 'lte', 'like', 'in']

function RowPoliciesTab() {
  const [datasets, setDatasets] = useState<DsDataset[]>([])
  const [datasetId, setDatasetId] = useState<number>()
  const [columns, setColumns] = useState<DsDatasetColumn[]>([])
  const [policies, setPolicies] = useState<BiRowPolicy[]>([])
  const [form] = Form.useForm()
  const pickedDataset = Form.useWatch('datasetId', form)

  useEffect(() => {
    void datasetApi.listWarehouse().then(setDatasets)
  }, [])

  const load = (id?: number) => {
    void biApi.listRowPolicies(id).then(setPolicies)
  }

  useEffect(() => {
    const id = pickedDataset ?? datasetId
    load(id)
    if (id) {
      void datasetApi.columns(id).then(setColumns)
    } else {
      setColumns([])
    }
  }, [datasetId, pickedDataset])

  const { rowSelection, batchDeleteToolbar } = useListBatchDelete<BiRowPolicy>({
    onDeleteOne: (id) => biApi.deleteRowPolicy(id),
    onAfter: () => load(datasetId),
    resetDeps: [datasetId, pickedDataset],
  })

  return (
    <>
      <div style={{ display: 'flex', gap: 8, marginBottom: 12, flexWrap: 'wrap', alignItems: 'center' }}>
        <Select
          allowClear
          placeholder="按数据集筛选"
          style={{ width: 240 }}
          value={datasetId}
          onChange={setDatasetId}
          options={datasets.map((d) => ({ value: d.id!, label: `${d.name} (#${d.id})` }))}
        />
        {batchDeleteToolbar}
      </div>
      <Form
        form={form}
        layout="inline"
        style={{ marginBottom: 12 }}
        onFinish={(values: BiRowPolicy) => {
          void biApi.saveRowPolicy(values).then(() => {
            form.resetFields()
            load(datasetId)
          })
        }}
      >
        <Form.Item name="datasetId" rules={[{ required: true }]}>
          <Select
            placeholder="数据集"
            style={{ width: 180 }}
            options={datasets.map((d) => ({ value: d.id!, label: d.name }))}
          />
        </Form.Item>
        <Form.Item name="roleCode" rules={[{ required: true }]}>
          <Select placeholder="角色" style={{ width: 140 }} options={ROLES.map((role) => ({ value: role, label: role }))} />
        </Form.Item>
        <Form.Item name="columnName" rules={[{ required: true }]}>
          <Select
            placeholder="列"
            style={{ width: 160 }}
            options={columns.map((c) => ({ value: c.columnName, label: c.columnAlias || c.columnName }))}
          />
        </Form.Item>
        <Form.Item name="op" initialValue="eq" rules={[{ required: true }]}>
          <Select style={{ width: 100 }} options={OPS.map((op) => ({ value: op, label: op }))} />
        </Form.Item>
        <Form.Item name="valueText" rules={[{ required: true }]}>
          <Input placeholder="值" />
        </Form.Item>
        <Button htmlType="submit" type="primary">添加策略</Button>
      </Form>
      <Table
        rowKey="id"
        size="small"
        dataSource={policies}
        pagination={false}
        rowSelection={rowSelection}
        columns={[
          { title: '数据集', dataIndex: 'datasetId' },
          { title: '角色', dataIndex: 'roleCode' },
          { title: '列', dataIndex: 'columnName' },
          { title: '操作符', dataIndex: 'op' },
          { title: '值', dataIndex: 'valueText' },
          {
            title: '',
            render: (_, row) => (
              <Popconfirm title="删除这条策略？" onConfirm={() => biApi.deleteRowPolicy(row.id!).then(() => load(datasetId))}>
                <Button size="small" danger>删除</Button>
              </Popconfirm>
            ),
          },
        ]}
      />
    </>
  )
}

function MandatoryFiltersTab() {
  const [datasets, setDatasets] = useState<DsDataset[]>([])
  const [datasetId, setDatasetId] = useState<number>()
  const [columns, setColumns] = useState<DsDatasetColumn[]>([])
  const [rows, setRows] = useState<BiMandatoryFilter[]>([])
  const [form] = Form.useForm()
  const pickedDataset = Form.useWatch('datasetId', form)

  useEffect(() => {
    void datasetApi.listWarehouse().then(setDatasets)
  }, [])

  const load = (id?: number) => {
    void biApi.listMandatoryFilters(id).then(setRows)
  }

  useEffect(() => {
    const id = pickedDataset ?? datasetId
    load(id)
    if (id) {
      void datasetApi.columns(id).then(setColumns)
    } else {
      setColumns([])
    }
  }, [datasetId, pickedDataset])

  const { rowSelection, batchDeleteToolbar } = useListBatchDelete<BiMandatoryFilter>({
    onDeleteOne: (id) => biApi.deleteMandatoryFilter(id),
    onAfter: () => load(datasetId),
    resetDeps: [datasetId, pickedDataset],
  })

  return (
    <>
      <div style={{ marginBottom: 8, color: 'rgba(0,0,0,0.45)', fontSize: 13 }}>
        全员必加条件会在编译 SQL 时强制 AND，优先级高于用户同列筛选。
      </div>
      <div style={{ display: 'flex', gap: 8, marginBottom: 12, flexWrap: 'wrap', alignItems: 'center' }}>
        <Select
          allowClear
          placeholder="按数据集筛选"
          style={{ width: 240 }}
          value={datasetId}
          onChange={setDatasetId}
          options={datasets.map((d) => ({ value: d.id!, label: `${d.name} (#${d.id})` }))}
        />
        {batchDeleteToolbar}
      </div>
      <Form
        form={form}
        layout="inline"
        style={{ marginBottom: 12 }}
        onFinish={(values: BiMandatoryFilter) => {
          void biApi.saveMandatoryFilter(values).then(() => {
            form.resetFields(['columnName', 'op', 'valueText'])
            load(datasetId)
          })
        }}
      >
        <Form.Item name="datasetId">
          <Select
            allowClear
            placeholder="数据集（空=项目级）"
            style={{ width: 200 }}
            options={datasets.map((d) => ({ value: d.id!, label: d.name }))}
          />
        </Form.Item>
        <Form.Item name="columnName" rules={[{ required: true }]}>
          <Select
            placeholder="列"
            style={{ width: 160 }}
            options={columns.map((c) => ({ value: c.columnName, label: c.columnAlias || c.columnName }))}
          />
        </Form.Item>
        <Form.Item name="op" initialValue="eq" rules={[{ required: true }]}>
          <Select style={{ width: 100 }} options={OPS.map((op) => ({ value: op, label: op }))} />
        </Form.Item>
        <Form.Item name="valueText" rules={[{ required: true }]}>
          <Input placeholder="值" />
        </Form.Item>
        <Button htmlType="submit" type="primary">添加必加过滤</Button>
      </Form>
      <Table
        rowKey="id"
        size="small"
        dataSource={rows}
        pagination={false}
        rowSelection={rowSelection}
        columns={[
          { title: '数据集', dataIndex: 'datasetId', render: (v) => (v == null ? '（项目级）' : v) },
          { title: '列', dataIndex: 'columnName' },
          { title: '操作符', dataIndex: 'op' },
          { title: '值', dataIndex: 'valueText' },
          {
            title: '',
            render: (_, row) => (
              <Popconfirm title="删除？" onConfirm={() => biApi.deleteMandatoryFilter(row.id!).then(() => load(datasetId))}>
                <Button size="small" danger>删除</Button>
              </Popconfirm>
            ),
          },
        ]}
      />
    </>
  )
}

export default function RowPolicyPanel() {
  return (
    <div style={{ marginTop: 24 }}>
      <Tabs
        items={[
          { key: 'row', label: '角色行策略', children: <RowPoliciesTab /> },
          { key: 'mandatory', label: '必加过滤', children: <MandatoryFiltersTab /> },
        ]}
      />
    </div>
  )
}