import {
  Alert,
  Button,
  Drawer,
  Form,
  Input,
  Modal,
  Popconfirm,
  Select,
  Space,
  Table,
  Tabs,
  Tag,
  Typography,
  Upload,
  Collapse,
  message,
} from 'antd'
import { useEffect, useMemo, useState } from 'react'
import QueryPreviewTable from '../components/QueryPreviewTable'
import { datasetApi, datasourceApi, warehouseApi } from '../api'
import type {
  DatasetColumnRequest,
  DatasetRequest,
  DsDataset,
  DsDatasetColumn,
  DsDatasource,
  DwDataDomain,
  QueryResult,
  RegisterOdsRequest,
} from '../api/types'
import { useAsyncAction } from '../hooks/useAsyncAction'
import { useCapabilities } from '../hooks/useCapabilities'
import ListKeywordSearch from '../components/ListKeywordSearch'
import { useDebouncedValue } from '../hooks/useDebouncedValue'
import { useListBatchDelete } from '../hooks/useListBatchDelete'
import { usePagedList } from '../hooks/usePagedList'
import { getProjectCode } from '../api/client'

const DATASET_LAYER_OPTIONS = [
  { value: 'ODS', label: 'ODS - 操作数据层' },
  { value: 'DWD', label: 'DWD - 明细数据层' },
  { value: 'DWS', label: 'DWS - 汇总数据层' },
  { value: 'DIM', label: 'DIM - 维度层' },
  { value: 'ADS', label: '应用数据层' },
  { value: 'ETL', label: 'ETL - 流程节点中间结果' },
]

const LAYER_TAB_ALL = '__ALL__'

function canSyncFromSource(record: DsDataset): boolean {
  return Boolean(record.datasourceId && record.sourceRef?.trim())
}

/** 与后端 WarehouseTableNaming.tableNameForContext 一致（预览用） */
function suggestWarehouseStorageRef(layer: string | undefined, code: string | undefined): string {
  const project = getProjectCode()
    .trim()
    .toLowerCase()
    .replace(/-/g, '_')
    .replace(/\s+/g, '_')
  const l = (layer ?? 'ODS').trim().toLowerCase().replace(/-/g, '_')
  const c = (code ?? '').trim().toLowerCase().replace(/-/g, '_').replace(/\s+/g, '_')
  if (!c || !project || !/^[a-z]/.test(c) || !/^[a-z]/.test(project)) return ''
  return `${project}_${l}_${c}`.slice(0, 64)
}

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
  const [layerTab, setLayerTab] = useState(LAYER_TAB_ALL)
  const [keyword, setKeyword] = useState('')
  const debouncedKeyword = useDebouncedValue(keyword)
  const layerParam = layerTab === LAYER_TAB_ALL ? undefined : layerTab
  const { records, loading, pagination, reload } = usePagedList(
    (page, size) =>
      datasetApi.page({
        page,
        size,
        layer: layerParam,
        keyword: debouncedKeyword || undefined,
      }),
    [layerTab, debouncedKeyword],
  )
  const [datasources, setDatasources] = useState<DsDatasource[]>([])
  const [domains, setDomains] = useState<DwDataDomain[]>([])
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
  const [schemaOpen, setSchemaOpen] = useState(false)
  const [schemaDatasetId, setSchemaDatasetId] = useState<number>()
  const [schemaCols, setSchemaCols] = useState<DatasetColumnRequest[]>([])
  const [sourceTables, setSourceTables] = useState<string[]>([])
  const [odsSourceTables, setOdsSourceTables] = useState<string[]>([])
  const { withLoading, isLoading } = useAsyncAction()
  const { rowSelection, batchDeleteToolbar } = useListBatchDelete<DsDataset>({
    onDeleteOne: (id) => datasetApi.delete(id, true),
    onAfter: reload,
    resetDeps: [layerTab, debouncedKeyword],
    description: (n) =>
      `将删除 ${n} 个数据集的元数据与列定义，并对已登记物理表执行 DROP（与单条删除一致）。`,
  })
  const { can } = useCapabilities()

  const editCode = Form.useWatch('code', form)
  const editLayer = Form.useWatch('layer', form)
  const editDatasetId = Form.useWatch('id', form)
  const editDatasourceId = Form.useWatch('datasourceId', form)

  const autoStorageRef = useMemo(
    () => suggestWarehouseStorageRef(editLayer, editCode),
    [editLayer, editCode],
  )

  const layerKey = (layer?: string) => (layer ?? 'ODS').trim().toUpperCase()

  useEffect(() => {
    void Promise.all([datasourceApi.list(), warehouseApi.listDomains()]).then(([ds, doms]) => {
      setDatasources(ds)
      setDomains(doms)
    })
  }, [])

  const loadSourceTables = (datasourceId: number | undefined, target: 'edit' | 'ods') => {
    if (!datasourceId) {
      if (target === 'edit') setSourceTables([])
      else setOdsSourceTables([])
      return
    }
    withLoading(target === 'edit' ? 'load-source-tables' : 'load-ods-tables', async () => {
      const tables = await datasourceApi.tables(datasourceId)
      if (target === 'edit') setSourceTables(tables)
      else setOdsSourceTables(tables)
    })
  }

  useEffect(() => {
    if (editOpen && editDatasourceId) {
      loadSourceTables(editDatasourceId, 'edit')
    }
    if (!editOpen) {
      setSourceTables([])
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [editOpen, editDatasourceId])

  useEffect(() => {
    if (!editOpen || editDatasetId) {
      return
    }
    if (autoStorageRef) {
      form.setFieldsValue({ storageRef: autoStorageRef, storageType: 'WAREHOUSE_TABLE' })
    }
  }, [editOpen, editDatasetId, autoStorageRef, form])

  const openEdit = (record?: DsDataset) => withLoading(record?.id ? `edit-${record.id}` : 'edit-new', async () => {
    if (record?.id) {
      form.resetFields()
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
      form.setFieldsValue({ layer: 'DWD', storageType: 'WAREHOUSE_TABLE' })
      setColRows([])
      setSourceTables([])
    }
    if (record?.datasourceId) {
      await datasourceApi.tables(record.datasourceId).then(setSourceTables)
    }
    setEditOpen(true)
  })

  const onDelete = (record: DsDataset) =>
    withLoading(`delete-${record.id}`, async () => {
      if (!record.id) return
      await datasetApi.delete(record.id, true)
      reload()
    }, { successMessage: '已删除' })

  const onSave = () => withLoading('modal-edit-save', async () => {
    const values = await form.validateFields()
    values.columns = colRows
    values.storageType = 'WAREHOUSE_TABLE'
    await datasetApi.save(values)
    setEditOpen(false)
    reload()
  }, { successMessage: '保存成功' })

  const onRegisterOds = () => withLoading('modal-ods-save', async () => {
    const values = await odsForm.validateFields()
    const result = await datasetApi.registerOds(values)
    setOdsOpen(false)
    reload()
    message.success(
      `试同步 ${result.dataset.rowCount ?? 0} 条成功，全量同步已在后台执行（任务 #${result.fullSyncLog.id ?? ''}）`,
    )
  })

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
    const result = isCsv
      ? await datasetApi.importCsv(file, {
          code: values.code,
          name: values.name,
          layer: values.layer,
          remark: values.remark,
        })
      : await datasetApi.importExcel(file, { code: values.code, name: values.name })
    setImportOpen(false)
    reload()
    message.success(
      `试导入 ${result.dataset.rowCount ?? 0} 条成功，全量写入数仓已在后台执行（任务 #${result.fullImportLog.id ?? ''}）`,
    )
  })

  const showColumns = (id: number) => withLoading(`columns-${id}`, async () => {
    setColumns(await datasetApi.columns(id))
    setColumnsOpen(true)
  })

  const showPreview = (id: number) => withLoading(`preview-${id}`, async () => {
    setPreview(await datasetApi.preview(id))
    setPreviewOpen(true)
  })

  const onSync = (id: number) =>
    withLoading(`sync-${id}`, async () => {
      const log = await datasetApi.sync(id)
      if (log.status === 'RUNNING') {
        message.success(`全量同步已提交（任务 #${log.id}），请稍后刷新列表查看行数`)
      } else {
        message.info(`同步 ${log.status}，行数 ${log.rowsSynced ?? '-'}`)
      }
      reload()
    })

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
      reload()
    }, { successMessage: '字段元数据已更新' })

  return (
    <div>
      <Space style={{ marginBottom: 16 }} wrap>
        <h2 style={{ margin: 0 }}>数据集</h2>
        <Button type="primary" loading={isLoading('edit-new')} onClick={() => openEdit()}>新建分层表</Button>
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
        onChange={(key) => {
          setLayerTab(key)
        }}
        style={{ marginBottom: 8 }}
        items={[
          { key: LAYER_TAB_ALL, label: '全部' },
          ...DATASET_LAYER_OPTIONS.map((o) => ({ key: o.value, label: o.value })),
        ]}
      />

      <div style={{ marginBottom: 12, display: 'flex', flexWrap: 'wrap', gap: 8, alignItems: 'center' }}>
        <ListKeywordSearch
          value={keyword}
          onChange={setKeyword}
          placeholder="搜索编码、名称、物理表…"
        />
        {batchDeleteToolbar}
      </div>

      <Table
        rowKey="id"
        loading={loading}
        dataSource={records}
        pagination={pagination}
        scroll={{ x: 1200 }}
        rowSelection={rowSelection}
        columns={[
          { title: 'ID', dataIndex: 'id', width: 70 },
          { title: '编码', dataIndex: 'code' },
          { title: '名称', dataIndex: 'name' },
          { title: '分层', dataIndex: 'layer', render: (v) => <Tag>{layerKey(v)}</Tag> },
          { title: '数仓物理表', dataIndex: 'storageRef', ellipsis: true },
          { title: '行数', dataIndex: 'rowCount' },
          {
            title: '操作',
            width: 460,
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
                {can('warehouse:alter_schema') ? (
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
                {canSyncFromSource(record) ? (
                  <Button
                    size="small"
                    loading={isLoading(`sync-${record.id}`)}
                    onClick={() => record.id && onSync(record.id)}
                  >
                    同步
                  </Button>
                ) : null}
                <Popconfirm
                  title="确认删除该数据集？"
                  description={
                    record.storageRef
                      ? `将删除元数据、列定义，并 DROP 数仓表 ${record.storageRef}`
                      : '将删除元数据与列定义'
                  }
                  onConfirm={() => onDelete(record)}
                >
                  <Button size="small" danger loading={isLoading(`delete-${record.id}`)}>
                    删除
                  </Button>
                </Popconfirm>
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
            <Form.Item name="domainId" label="数据域" style={{ width: 220 }}>
              <Select
                allowClear
                showSearch
                optionFilterProp="label"
                placeholder="指标源表须挂载"
                options={domains.map((d) => ({ value: d.id, label: d.name ?? d.code }))}
              />
            </Form.Item>
          </Space>
          {layerKey(editLayer) === 'ODS' && !editDatasetId ? (
            <Alert
              type="info"
              showIcon
              style={{ marginBottom: 12 }}
              message="ODS 从外部数据库入仓请使用顶部「注册 ODS」。此处用于 DWD/DWS/DIM/ADS 等分层逻辑表登记。"
            />
          ) : null}
          {layerKey(editLayer) !== 'ODS' || editDatasetId ? (
            <Space style={{ width: '100%' }} align="start">
              <Form.Item name="datasourceId" label="数据源（可选）" style={{ flex: 1 }}>
                <Select
                  allowClear
                  showSearch
                  optionFilterProp="label"
                  options={datasources.map((d) => ({ value: d.id, label: d.name }))}
                  onChange={(id) => {
                    form.setFieldValue('sourceRef', undefined)
                    loadSourceTables(id, 'edit')
                  }}
                />
              </Form.Item>
              <Form.Item name="sourceRef" label="源表（可选）" style={{ flex: 1 }}>
                <Select
                  allowClear
                  showSearch
                  placeholder={editDatasourceId ? '选择源表' : '请先选择数据源'}
                  disabled={!editDatasourceId}
                  loading={isLoading('load-source-tables')}
                  options={sourceTables.map((t) => ({ value: t, label: t }))}
                />
              </Form.Item>
            </Space>
          ) : null}
          <Form.Item name="storageType" hidden initialValue="WAREHOUSE_TABLE">
            <Input />
          </Form.Item>
          <Form.Item
            name="storageRef"
            label="数仓物理表"
            extra="按规则自动生成：{项目}_{分层}_{编码}，数据一律落在项目数仓库"
          >
            <Input readOnly={!editDatasetId} placeholder={autoStorageRef || '填写编码与分层后生成'} />
          </Form.Item>
          <Form.Item name="remark" label="备注"><Input.TextArea rows={2} /></Form.Item>
        </Form>
        <div style={{ marginTop: 16 }}>
          <Collapse
            bordered={false}
            size="small"
            style={{ marginBottom: 8 }}
            items={[
              {
                key: 'cols-help',
                label: '列定义有什么用？',
                children: (
                  <Typography.Paragraph type="secondary" style={{ marginBottom: 0, fontSize: 13 }}>
                    列定义是数据集的<strong>字段元数据</strong>（物理列名、类型、别名、注释），用于：数据集预览与同步后的结构展示；
                    Schema 向量重建与 AI 问数/ETL 的语义检索；DWD 及以上「字段设计」。从数据源<strong>注册 ODS</strong>时会自动从源表拉取列，一般无需手填；
                    手工新建 DWD/DWS 表结构时可在此维护或稍后在「字段设计」中维护。
                  </Typography.Paragraph>
                ),
              },
            ]}
          />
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
        width={560}
      >
        <Collapse
          bordered={false}
          size="small"
          style={{ marginBottom: 16 }}
          items={[
            {
              key: 'ods-naming',
              label: '命名规则说明',
              children: (
                <Typography.Paragraph style={{ marginBottom: 0 }} type="secondary">
                  <ul style={{ margin: 0, paddingLeft: 20 }}>
                    <li>
                      <strong>源表</strong>：外部数据源里的真实表名（与「数据源 → 表列表」一致），同步时从此表读数据。
                    </li>
                    <li>
                      <strong>数据集编码</strong>：平台内唯一逻辑标识（小写字母开头，仅 <Typography.Text code>a-z</Typography.Text>、
                      <Typography.Text code>0-9</Typography.Text>、<Typography.Text code>_</Typography.Text>）。
                      用于生成数仓物理表，不必与源表同名。
                    </li>
                    <li>
                      <strong>数据集名称</strong>：列表与下拉里给人看的名称（可中文），不参与建表。
                    </li>
                    <li>
                      <strong>数仓物理表</strong>：
                      <Typography.Text code>{'{项目 code}_ods_{数据集编码}'}</Typography.Text>
                      。当前项目示例：编为 <Typography.Text code>order</Typography.Text> 时，物理表约为{' '}
                      <Typography.Text code>{`${getProjectCode()}_ods_order`}</Typography.Text>（注册成功后见列表「物理表」列）。
                    </li>
                  </ul>
                </Typography.Paragraph>
              ),
            },
          ]}
        />
        <Form form={odsForm} layout="vertical">
          <Form.Item
            name="datasourceId"
            label="数据源"
            rules={[{ required: true }]}
          >
            <Select
              showSearch
              optionFilterProp="label"
              options={datasources.map((d) => ({ value: d.id, label: d.name }))}
              onChange={(id) => {
                odsForm.setFieldValue('sourceTable', undefined)
                loadSourceTables(id, 'ods')
              }}
            />
          </Form.Item>
          <Form.Item
            name="sourceTable"
            label="源表"
            rules={[{ required: true }]}
            extra="外部库表名，非数仓物理表"
          >
            <Select
              showSearch
              placeholder="请先选择数据源"
              loading={isLoading('load-ods-tables')}
              options={odsSourceTables.map((t) => ({ value: t, label: t }))}
            />
          </Form.Item>
          <Form.Item
            name="code"
            label="数据集编码"
            rules={[{ required: true }]}
            extra="生成数仓表名用，建议英文短标识"
          >
            <Input placeholder="例如 order" />
          </Form.Item>
          <Form.Item
            name="name"
            label="数据集名称"
            rules={[{ required: true }]}
            extra="仅展示用"
          >
            <Input placeholder="例如 订单 ODS" />
          </Form.Item>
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
