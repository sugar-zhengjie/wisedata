import {
  Button,
  Drawer,
  Form,
  Input,
  Modal,
  Select,
  Space,
  Table,
  Tabs,
  Tag,
  Upload,
  message,
} from 'antd'
import { useEffect, useState } from 'react'
import QueryPreviewTable from '../components/QueryPreviewTable'
import { datasetApi, datasourceApi, knowledgeApi } from '../api'
import type {
  DatasetColumnRequest,
  DatasetRequest,
  DsDataset,
  DsDatasetColumn,
  DsDatasource,
  QueryResult,
  RegisterOdsRequest,
} from '../api/types'
import { useAsyncAction } from '../hooks/useAsyncAction'
import { useCapabilities } from '../hooks/useCapabilities'

const DATASET_LAYER_OPTIONS = [
  { value: 'ODS', label: 'ODS - 操作数据层' },
  { value: 'DWD', label: 'DWD - 明细数据层' },
  { value: 'DWS', label: 'DWS - 汇总数据层' },
  { value: 'DIM', label: 'DIM - 维度层' },
  { value: 'ADS', label: 'ADS - 应用数据层' },
]

const LAYER_TAB_ALL = '__ALL__'

function suggestCodeFromFilename(filename: string): string {
  const base = filename.replace(/\.[^.]+$/, '').trim()
  let code = base.toLowerCase().replace(/[^a-z0-9]+/g, '_').replace(/^_+|_+$/g, '')
  if (!code) {
    code = 'import_dataset'
  }
  if (!/^[a-z]/.test(code)) {
    code = `ds_${code}`
  }
  return code.slice(0, 128)
}

function suggestNameFromFilename(filename: string): string {
  return filename.replace(/\.[^.]+$/, '').trim() || '导入数据集'
}

export default function DatasetsPage() {
  const [list, setList] = useState<DsDataset[]>([])
  const [datasources, setDatasources] = useState<DsDatasource[]>([])
  const [loading, setLoading] = useState(false)
  const [editOpen, setEditOpen] = useState(false)
  const [odsOpen, setOdsOpen] = useState(false)
  const [importOpen, setImportOpen] = useState(false)
  const [previewOpen, setPreviewOpen] = useState(false)
  const [columnsOpen, setColumnsOpen] = useState(false)
  const [preview, setPreview] = useState<QueryResult>()
  const [columns, setColumns] = useState<DsDatasetColumn[]>([])
  const [form] = Form.useForm<DatasetRequest>()
  const [odsForm] = Form.useForm<RegisterOdsRequest>()
  const [importForm] = Form.useForm()
  const [colRows, setColRows] = useState<DatasetColumnRequest[]>([])
  const [importCodeOptions, setImportCodeOptions] = useState<{ value: string; label: string }[]>([])
  const [layerTab, setLayerTab] = useState(LAYER_TAB_ALL)
  const [schemaOpen, setSchemaOpen] = useState(false)
  const [schemaDatasetId, setSchemaDatasetId] = useState<number>()
  const [schemaCols, setSchemaCols] = useState<DatasetColumnRequest[]>([])
  const { withLoading, isLoading } = useAsyncAction()
  const { can } = useCapabilities()

  const filteredList =
    layerTab === LAYER_TAB_ALL ? list : list.filter((d) => (d.layer ?? 'ODS') === layerTab)

  const load = async () => {
    setLoading(true)
    try {
      const [datasets, ds] = await Promise.all([datasetApi.list(), datasourceApi.list()])
      setList(datasets)
      setDatasources(ds)
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    load()
  }, [])

  const openEdit = (record?: DsDataset) => withLoading(record?.id ? `edit-${record.id}` : 'edit-new', async () => {
    if (record?.id) {
      const cols = await datasetApi.columns(record.id)
      form.setFieldsValue({ ...record, columns: cols })
      setColRows(cols.map((c) => ({
        columnName: c.columnName,
        columnAlias: c.columnAlias,
        columnType: c.columnType,
        nullableFlag: c.nullableFlag,
        columnComment: c.columnComment,
        ordinalPos: c.ordinalPos,
      })))
    } else {
      form.resetFields()
      form.setFieldsValue({ layer: 'ODS', storageType: 'WAREHOUSE_TABLE' })
      setColRows([])
    }
    setEditOpen(true)
  })

  const onSave = () => withLoading('modal-edit-save', async () => {
    const values = await form.validateFields()
    values.columns = colRows
    await datasetApi.save(values)
    setEditOpen(false)
    await load()
  }, { successMessage: '保存成功' })

  const onRegisterOds = () => withLoading('modal-ods-save', async () => {
    const values = await odsForm.validateFields()
    await datasetApi.registerOds(values)
    setOdsOpen(false)
    await load()
  }, { successMessage: 'ODS 注册成功' })

  const onImportFileChange = (info: { fileList: { originFileObj?: File; name?: string; uid?: string }[] }) => {
    importForm.setFieldsValue({ file: info.fileList })

    const file = info.fileList[0]?.originFileObj
    const filename = file?.name ?? info.fileList[0]?.name
    if (!filename) {
      setImportCodeOptions([])
      importForm.setFieldsValue({ code: undefined, name: undefined })
      return
    }
    const code = suggestCodeFromFilename(filename)
    const name = suggestNameFromFilename(filename)
    setImportCodeOptions([{ value: code, label: `${code}（根据文件名生成）` }])
    importForm.setFieldsValue({ code, name })
  }

  const onImport = () => withLoading('modal-import-save', async () => {
    const values = await importForm.validateFields()
    const fileList = values.file as { originFileObj?: File }[] | undefined
    const file = fileList?.[0]?.originFileObj
    if (!file) {
      message.warning('请选择文件')
      throw new Error('file required')
    }
    const isCsv = values.format === 'csv'
    if (isCsv) {
      await datasetApi.importCsv(file, {
        code: values.code,
        name: values.name,
        layer: values.layer,
        remark: values.remark,
      })
    } else {
      await datasetApi.importExcel(file, { code: values.code, name: values.name })
    }
    setImportOpen(false)
    await load()
  }, { successMessage: '导入成功' })

  const showColumns = (id: number) => withLoading(`columns-${id}`, async () => {
    setColumns(await datasetApi.columns(id))
    setColumnsOpen(true)
  })

  const showPreview = (id: number) => withLoading(`preview-${id}`, async () => {
    setPreview(await datasetApi.preview(id))
    setPreviewOpen(true)
  })

  const onSync = (id: number) => withLoading(`sync-${id}`, async () => {
    const log = await datasetApi.sync(id)
    message.info(`同步 ${log.status}, 行数 ${log.rowsSynced}`)
    await load()
  })

  const onReindex = (id: number) => withLoading(`reindex-${id}`, async () => {
    await knowledgeApi.reindexSchema(id)
  }, { successMessage: 'Schema 向量已重建' })

  const openSchemaDesign = (record: DsDataset) =>
    withLoading(`schema-${record.id}`, async () => {
      if (!record.id) return
      const cols = await datasetApi.columns(record.id)
      setSchemaCols(
        cols.map((c) => ({
          columnName: c.columnName,
          columnAlias: c.columnAlias,
          columnType: c.columnType,
          nullableFlag: c.nullableFlag,
          columnComment: c.columnComment,
          ordinalPos: c.ordinalPos,
        })),
      )
      setSchemaDatasetId(record.id)
      setSchemaOpen(true)
    })

  const onSaveSchema = () =>
    withLoading('schema-save', async () => {
      if (!schemaDatasetId) return
      await datasetApi.replaceColumns(schemaDatasetId, schemaCols)
      setSchemaOpen(false)
      await load()
    }, { successMessage: '字段元数据已更新' })

  return (
    <div>
      <Space style={{ marginBottom: 16 }} wrap>
        <h2 style={{ margin: 0 }}>数据集</h2>
        <Button type="primary" loading={isLoading('edit-new')} onClick={() => openEdit()}>新建</Button>
        <Button onClick={() => { odsForm.resetFields(); setOdsOpen(true) }}>注册 ODS</Button>
        <Button onClick={() => {
          importForm.resetFields()
          importForm.setFieldsValue({ format: 'csv', layer: 'ODS' })
          setImportCodeOptions([])
          setImportOpen(true)
        }}>导入文件</Button>
      </Space>

      <Tabs
        activeKey={layerTab}
        onChange={setLayerTab}
        style={{ marginBottom: 8 }}
        items={[
          { key: LAYER_TAB_ALL, label: '全部' },
          ...DATASET_LAYER_OPTIONS.map((o) => ({ key: o.value, label: o.value })),
        ]}
      />

      <Table
        rowKey="id"
        loading={loading}
        dataSource={filteredList}
        scroll={{ x: 1200 }}
        columns={[
          { title: 'ID', dataIndex: 'id', width: 70 },
          { title: '编码', dataIndex: 'code' },
          { title: '名称', dataIndex: 'name' },
          { title: '分层', dataIndex: 'layer', render: (v) => <Tag>{v}</Tag> },
          { title: '存储类型', dataIndex: 'storageType' },
          { title: '物理表', dataIndex: 'storageRef', ellipsis: true },
          { title: '行数', dataIndex: 'rowCount' },
          {
            title: '操作',
            width: 400,
            fixed: 'right',
            render: (_, record) => (
              <Space wrap>
                <Button
                  size="small"
                  loading={isLoading(`edit-${record.id}`)}
                  onClick={() => openEdit(record)}
                >
                  编辑
                </Button>
                <Button
                  size="small"
                  loading={isLoading(`columns-${record.id}`)}
                  onClick={() => record.id && showColumns(record.id)}
                >
                  列
                </Button>
                {record.layer && record.layer !== 'ODS' && can('warehouse:alter_schema') ? (
                  <Button
                    size="small"
                    loading={isLoading(`schema-${record.id}`)}
                    onClick={() => openSchemaDesign(record)}
                  >
                    字段设计
                  </Button>
                ) : null}
                <Button
                  size="small"
                  loading={isLoading(`preview-${record.id}`)}
                  onClick={() => record.id && showPreview(record.id)}
                >
                  预览
                </Button>
                <Button
                  size="small"
                  loading={isLoading(`sync-${record.id}`)}
                  onClick={() => record.id && onSync(record.id)}
                >
                  同步
                </Button>
                <Button
                  size="small"
                  loading={isLoading(`reindex-${record.id}`)}
                  onClick={() => record.id && onReindex(record.id)}
                >
                  Reindex
                </Button>
              </Space>
            ),
          },
        ]}
      />

      <Modal
        title="数据集"
        open={editOpen}
        onOk={onSave}
        confirmLoading={isLoading('modal-edit-save')}
        onCancel={() => !isLoading('modal-edit-save') && setEditOpen(false)}
        maskClosable={!isLoading('modal-edit-save')}
        width={800}
      >
        <Form form={form} layout="vertical">
          <Form.Item name="id" hidden><Input /></Form.Item>
          <Space style={{ width: '100%' }} align="start">
            <Form.Item name="code" label="编码" rules={[{ required: true }]} style={{ flex: 1 }}>
              <Input />
            </Form.Item>
            <Form.Item name="name" label="名称" rules={[{ required: true }]} style={{ flex: 1 }}><Input /></Form.Item>
            <Form.Item name="layer" label="分层" style={{ width: 180 }}>
              <Select options={DATASET_LAYER_OPTIONS} />
            </Form.Item>
          </Space>
          <Space style={{ width: '100%' }} align="start">
            <Form.Item name="datasourceId" label="数据源" style={{ flex: 1 }}>
              <Select allowClear options={datasources.map((d) => ({ value: d.id, label: d.name }))} />
            </Form.Item>
            <Form.Item name="sourceRef" label="源表" style={{ flex: 1 }}><Input /></Form.Item>
          </Space>
          <Space style={{ width: '100%' }} align="start">
            <Form.Item name="storageType" label="存储类型" style={{ flex: 1 }}><Input /></Form.Item>
            <Form.Item name="storageRef" label="物理表/路径" style={{ flex: 1 }}><Input /></Form.Item>
          </Space>
          <Form.Item name="remark" label="备注"><Input.TextArea rows={2} /></Form.Item>
        </Form>
        <div style={{ marginTop: 16 }}>
          <Space style={{ marginBottom: 8 }}>
            <strong>列定义</strong>
            <Button size="small" onClick={() => setColRows([...colRows, { columnName: '', columnType: 'VARCHAR', nullableFlag: true, ordinalPos: colRows.length }])}>添加列</Button>
          </Space>
          <Table
            size="small"
            pagination={false}
            dataSource={colRows.map((r, i) => ({ ...r, _idx: i }))}
            rowKey="_idx"
            columns={[
              { title: '物理列名', render: (_, __, i) => <Input value={colRows[i].columnName} onChange={(e) => { const n = [...colRows]; n[i] = { ...n[i], columnName: e.target.value }; setColRows(n) }} /> },
              { title: '别名', render: (_, __, i) => <Input value={colRows[i].columnAlias} onChange={(e) => { const n = [...colRows]; n[i] = { ...n[i], columnAlias: e.target.value }; setColRows(n) }} /> },
              { title: '类型', render: (_, __, i) => <Input value={colRows[i].columnType} onChange={(e) => { const n = [...colRows]; n[i] = { ...n[i], columnType: e.target.value }; setColRows(n) }} /> },
              { title: '注释', render: (_, __, i) => <Input value={colRows[i].columnComment} onChange={(e) => { const n = [...colRows]; n[i] = { ...n[i], columnComment: e.target.value }; setColRows(n) }} /> },
              { title: '操作', width: 80, render: (_, __, i) => <Button size="small" danger onClick={() => setColRows(colRows.filter((_, j) => j !== i))}>删</Button> },
            ]}
          />
        </div>
      </Modal>

      <Modal
        title="注册 ODS"
        open={odsOpen}
        onOk={onRegisterOds}
        confirmLoading={isLoading('modal-ods-save')}
        onCancel={() => !isLoading('modal-ods-save') && setOdsOpen(false)}
        maskClosable={!isLoading('modal-ods-save')}
      >
        <Form form={odsForm} layout="vertical">
          <Form.Item name="datasourceId" label="数据源" rules={[{ required: true }]}>
            <Select options={datasources.map((d) => ({ value: d.id, label: d.name }))} />
          </Form.Item>
          <Form.Item name="sourceTable" label="源表" rules={[{ required: true }]}><Input /></Form.Item>
          <Form.Item name="code" label="数据集编码" rules={[{ required: true }]}><Input /></Form.Item>
          <Form.Item name="name" label="数据集名称" rules={[{ required: true }]}><Input /></Form.Item>
          <Form.Item name="remark" label="备注"><Input /></Form.Item>
        </Form>
      </Modal>

      <Modal
        title="导入文件"
        open={importOpen}
        onOk={onImport}
        confirmLoading={isLoading('modal-import-save')}
        onCancel={() => !isLoading('modal-import-save') && setImportOpen(false)}
        maskClosable={!isLoading('modal-import-save')}
      >
        <Form form={importForm} layout="vertical" initialValues={{ format: 'csv', layer: 'ODS' }}>
          <Form.Item
            name="file"
            label="文件"
            valuePropName="fileList"
            getValueFromEvent={(e) => e?.fileList}
            rules={[{
              validator: (_, value: { originFileObj?: File }[] | undefined) =>
                value?.length && value[0]?.originFileObj
                  ? Promise.resolve()
                  : Promise.reject(new Error('请选择文件')),
            }]}
          >
            <Upload
              beforeUpload={() => false}
              maxCount={1}
              accept=".csv,.xlsx,.xls"
              onChange={onImportFileChange}
              disabled={isLoading('modal-import-save')}
            >
              <Button>选择文件</Button>
            </Upload>
          </Form.Item>
          <Form.Item name="format" label="格式" rules={[{ required: true }]}>
            <Select options={[{ value: 'csv', label: 'CSV' }, { value: 'excel', label: 'Excel' }]} />
          </Form.Item>
          <Form.Item
            name="code"
            label="编码"
            rules={[{ required: true, message: '请先选择文件以生成编码' }]}
            extra="选择文件后自动根据文件名生成，从下拉列表确认即可"
          >
            <Select
              placeholder="请先选择文件"
              options={importCodeOptions}
              disabled={importCodeOptions.length === 0}
            />
          </Form.Item>
          <Form.Item name="name" label="名称" rules={[{ required: true }]}>
            <Input placeholder="选择文件后自动填充，可修改" />
          </Form.Item>
          <Form.Item name="layer" label="分层" rules={[{ required: true }]}>
            <Select options={DATASET_LAYER_OPTIONS} />
          </Form.Item>
          <Form.Item name="remark" label="备注"><Input /></Form.Item>
        </Form>
      </Modal>

      <Drawer title="数据预览" width={900} open={previewOpen} onClose={() => setPreviewOpen(false)}>
        <QueryPreviewTable data={preview} />
      </Drawer>

      <Drawer title="列定义" width={600} open={columnsOpen} onClose={() => setColumnsOpen(false)}>
        <Table rowKey="id" dataSource={columns} pagination={false} columns={[
          { title: '物理列名', dataIndex: 'columnName' },
          { title: '别名', dataIndex: 'columnAlias' },
          { title: '类型', dataIndex: 'columnType' },
          { title: '可空', dataIndex: 'nullableFlag', render: (v) => String(v) },
          { title: '注释', dataIndex: 'columnComment' },
        ]} />
      </Drawer>

      <Modal
        title="字段设计（DWD+ 元数据）"
        width={880}
        open={schemaOpen}
        onCancel={() => setSchemaOpen(false)}
        onOk={onSaveSchema}
        confirmLoading={isLoading('schema-save')}
      >
        <Table
          rowKey={(_, i) => String(i)}
          dataSource={schemaCols}
          pagination={false}
          columns={[
            {
              title: '物理列名',
              dataIndex: 'columnName',
              render: (v, _, i) => (
                <Input
                  value={v}
                  onChange={(e) => {
                    const next = [...schemaCols]
                    next[i] = { ...next[i], columnName: e.target.value }
                    setSchemaCols(next)
                  }}
                />
              ),
            },
            {
              title: '类型',
              dataIndex: 'columnType',
              render: (v, _, i) => (
                <Input
                  value={v}
                  onChange={(e) => {
                    const next = [...schemaCols]
                    next[i] = { ...next[i], columnType: e.target.value }
                    setSchemaCols(next)
                  }}
                />
              ),
            },
            {
              title: '别名',
              dataIndex: 'columnAlias',
              render: (v, _, i) => (
                <Input
                  value={v}
                  onChange={(e) => {
                    const next = [...schemaCols]
                    next[i] = { ...next[i], columnAlias: e.target.value }
                    setSchemaCols(next)
                  }}
                />
              ),
            },
          ]}
        />
        <Button
          style={{ marginTop: 12 }}
          onClick={() => setSchemaCols([...schemaCols, { columnName: 'new_col', columnType: 'varchar', nullableFlag: true }])}
        >
          添加列
        </Button>
      </Modal>
    </div>
  )
}
