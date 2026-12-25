import {
  Button,
  Drawer,
  Form,
  Input,
  Modal,
  Spin,
  Popconfirm,
  Select,
  Space,
  Table,
  Tabs,
  Tag,
  Tooltip,
  Typography,
  message,
} from 'antd'
import { useEffect, useMemo, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { datasetApi, etlApi } from '../api'
import EtlPreviewRunChain from '../components/EtlPreviewRunChain'
import type { DsDataset, EtlFlow, PreviewResult } from '../api/types'
import {
  etlFlowCanSubmit,
  etlFlowStatusLabel,
  etlFlowStatusTagColor,
  resolveEtlFlowOrigin,
} from '../api/types'
import { useAsyncAction } from '../hooks/useAsyncAction'
import { useCapabilities } from '../hooks/useCapabilities'
import { useLatestFullJobs } from '../hooks/useLatestFullJobs'
import { etlJobProgressHint, etlJobProgressInline } from '../components/etl/etlJobProgress'
import ListKeywordSearch from '../components/ListKeywordSearch'
import { useDebouncedValue } from '../hooks/useDebouncedValue'
import { useListBatchDelete } from '../hooks/useListBatchDelete'
import { usePagedList } from '../hooks/usePagedList'
import { formatDateTime } from '../utils/formatDateTime'

type OriginTab = 'all' | 'cleaning' | 'workflow_spawn'

export default function EtlFlowsPage() {
  const [originTab, setOriginTab] = useState<OriginTab>('cleaning')
  const [keyword, setKeyword] = useState('')
  const debouncedKeyword = useDebouncedValue(keyword)
  const { records, loading, pagination, reload } = usePagedList(
    (page, size) =>
      etlApi.pageFlows({
        page,
        size,
        origin: originTab === 'all' ? undefined : originTab,
        keyword: debouncedKeyword || undefined,
      }),
    [originTab, debouncedKeyword],
  )
  const [datasets, setDatasets] = useState<DsDataset[]>([])
  const [previewDrawer, setPreviewDrawer] = useState<{
    open: boolean
    flowId?: number
    flowName?: string
    preview: PreviewResult | null
  }>({ open: false, preview: null })
  const [aiOpen, setAiOpen] = useState(false)
  const [aiForm] = Form.useForm<{ name?: string; message: string; datasetIds?: number[] }>()
  const navigate = useNavigate()
  const { withLoading, isLoading } = useAsyncAction()
  const { can } = useCapabilities()
  const { rowSelection, batchDeleteToolbar } = useListBatchDelete<EtlFlow>({
    onDeleteOne: (id) => etlApi.deleteFlow(id),
    onDeleteBatch: (ids) => etlApi.deleteFlowsBatch(ids),
    onAfter: reload,
    resetDeps: [originTab, debouncedKeyword],
    title: '批量删除所选流程？',
    description: (count) => `将删除 ${count} 个 ETL 流程及其节点与连线，且不可恢复。`,
  })

  useEffect(() => {
    datasetApi.listWarehouse().then(setDatasets)
  }, [])

  const flowIds = useMemo(
    () => records.map((f) => f.id).filter((id): id is number => id != null),
    [records],
  )
  const { latestFullByFlowId, refreshLatestFullJobs } = useLatestFullJobs(flowIds)

  useEffect(() => {
    const running = Object.values(latestFullByFlowId).some(
      (j) => j.status === 'RUNNING' || j.status === 'PENDING',
    )
    if (!running) return
    const timer = window.setInterval(() => void refreshLatestFullJobs(), 4000)
    return () => window.clearInterval(timer)
  }, [latestFullByFlowId, refreshLatestFullJobs])

  const jobStatusColor: Record<string, string> = {
    SUCCESS: 'green',
    RUNNING: 'blue',
    FAILED: 'red',
    CANCELLED: 'orange',
    PENDING: 'processing',
  }

  const onRun = (id: number) =>
    withLoading(`run-${id}`, async () => {
      const job = await etlApi.runFlow(id)
      const runId = job.id
      if (!runId) {
        message.error('未返回作业 ID')
        return
      }
      await refreshLatestFullJobs()
      message.success(`已启动全量作业 #${runId}，列表显示运行中；完成后请点「刷新全量状态」或打开 ETL 作业查看`)
    })

  const onRefreshFullRuns = () =>
    withLoading('refresh-runs', async () => {
      await refreshLatestFullJobs()
      message.success('已刷新最近全量状态')
    })

  const onPreview = (record: EtlFlow) => {
    const id = record.id
    if (id == null) return
    setPreviewDrawer({ open: true, flowId: id, flowName: record.name, preview: null })
    void withLoading(`preview-${id}`, async () => {
      const preview = await etlApi.previewFlow(id)
      setPreviewDrawer((prev) => (prev.flowId === id ? { ...prev, preview } : prev))
    }, { successMessage: '预览完成' })
  }

  const closePreviewDrawer = () => {
    setPreviewDrawer({ open: false, preview: null })
  }

  const onDelete = (id: number) => withLoading(`delete-${id}`, async () => {
    await etlApi.deleteFlow(id)
    reload()
  }, { successMessage: '删除成功' })

  const onAiGenerate = () =>
    withLoading('ai-draft', async () => {
      const values = await aiForm.validateFields()
      const res = await etlApi.draftFromAi({
        message: values.message,
        name: values.name || 'AI 数据清洗',
        datasetIds: values.datasetIds,
      })
      if (!res.flow.id) {
        message.error('规划器未返回流程 ID')
        return
      }
      setAiOpen(false)
      aiForm.resetFields()
      message.success('已生成清洗 DAG，请在画布中调整')
      navigate(`/etl/flows/${res.flow.id}`, { state: { openAi: false } })
    })

  const datasetOptions = datasets
    .filter((d) => d.id != null)
    .map((d) => ({ value: d.id as number, label: `#${d.id} ${d.name} (${d.code})` }))

  return (
    <div>
      <Space style={{ marginBottom: 12 }} wrap>
        <h2 style={{ margin: 0 }}>数据清洗流程（ETL）</h2>
        <Button type="primary" onClick={() => setAiOpen(true)}>AI 规划生成</Button>
        <Button onClick={() => navigate('/etl/flows/new', { state: { openAi: true } })}>空白画布 + AI</Button>
        <Button onClick={() => navigate('/etl/flows/new')}>空白画布</Button>
        <Link to="/etl/jobs"><Button type="link">ETL 作业（进度 / 失败详情）</Button></Link>
        <Link to="/workbench"><Button type="link">慧数助手</Button></Link>
      </Space>

      <Tabs
        activeKey={originTab}
        onChange={(k) => setOriginTab(k as OriginTab)}
        style={{ marginBottom: 8 }}
        items={[
          { key: 'cleaning', label: '数据清洗（主）' },
          { key: 'workflow_spawn', label: '问数衍生草案' },
          { key: 'all', label: '全部' },
        ]}
      />

      <Space wrap style={{ marginBottom: 12 }}>
        <ListKeywordSearch value={keyword} onChange={setKeyword} placeholder="搜索流程名称、描述…" />
        <Button
          loading={isLoading('refresh-runs')}
          onClick={() => void onRefreshFullRuns()}
        >
          刷新全量状态
        </Button>
        {batchDeleteToolbar}
      </Space>

      <Table
        rowKey="id"
        loading={loading}
        dataSource={records}
        pagination={pagination}
        rowSelection={rowSelection}
        columns={[
          { title: 'ID', dataIndex: 'id', width: 70 },
          { title: '名称', dataIndex: 'name', ellipsis: true },
          {
            title: '来源',
            width: 120,
            render: (_, record) =>
              resolveEtlFlowOrigin(record) === 'workflow_spawn' ? (
                <Tag color="purple">问数衍生</Tag>
              ) : (
                <Tag color="blue">数据清洗</Tag>
              ),
          },
          {
            title: '状态',
            dataIndex: 'status',
            width: 100,
            render: (s) => (
              <Tag color={etlFlowStatusTagColor(s)}>{etlFlowStatusLabel(s)}</Tag>
            ),
          },
          {
            title: '最近全量',
            width: 200,
            render: (_, record) => {
              const fid = record.id
              if (fid == null) return '—'
              const job = latestFullByFlowId[fid]
              if (!job?.id) {
                return <Typography.Text type="secondary">未运行</Typography.Text>
              }
              const hint = etlJobProgressHint(job)
              const inline = etlJobProgressInline(job)
              const tag = (
                <Link to="/etl/jobs">
                  <Tag color={jobStatusColor[job.status ?? ''] || 'default'} style={{ margin: 0 }}>
                    #{job.id} {job.status ?? '?'}
                  </Tag>
                </Link>
              )
              const body = (
                <Space direction="vertical" size={0}>
                  {tag}
                  {inline ? (
                    <Typography.Text
                      type={job.status === 'FAILED' ? 'danger' : 'secondary'}
                      style={{ fontSize: 12, maxWidth: 180 }}
                      ellipsis={{ tooltip: hint }}
                    >
                      {inline}
                    </Typography.Text>
                  ) : null}
                </Space>
              )
              if (hint) {
                return (
                  <Tooltip title={<span style={{ whiteSpace: 'pre-wrap' }}>{hint}</span>}>
                    {body}
                  </Tooltip>
                )
              }
              return body
            },
          },
          {
            title: '创建时间',
            dataIndex: 'createdAt',
            width: 168,
            render: (v: string | undefined) => formatDateTime(v),
          },
          {
            title: '更新时间',
            dataIndex: 'updatedAt',
            width: 168,
            render: (v: string | undefined) => formatDateTime(v),
          },
          { title: '版本', dataIndex: 'version', width: 70 },
          { title: '输出数据集', dataIndex: 'outputDatasetId', width: 110 },
          { title: '描述', dataIndex: 'description', ellipsis: true },
          {
            title: '启用',
            dataIndex: 'enabled',
            width: 70,
            render: (v) => (v ? <Tag color="green">是</Tag> : <Tag>否</Tag>),
          },
          {
            title: '操作',
            width: 340,
            fixed: 'right',
            render: (_, record) => (
              <Space wrap>
                <Link to={record.id != null ? `/etl/flows/${record.id}` : '/etl/flows/new'}>
                  <Button size="small" type="primary" disabled={record.id == null}>设计</Button>
                </Link>
                {etlFlowCanSubmit(record.status) ? (
                  <Button
                    size="small"
                    disabled={!can('etl:submit')}
                    loading={isLoading(`submit-${record.id}`)}
                    onClick={() =>
                      record.id &&
                      void withLoading(`submit-${record.id}`, async () => {
                        await etlApi.submitFlow(record.id!)
                        reload()
                        message.success('已提交审批')
                      })
                    }
                  >
                    提交审批
                  </Button>
                ) : record.status === 'PENDING_APPROVAL' ? (
                  <Link to="/governance/approvals">
                    <Button size="small" type="link">
                      审批中…
                    </Button>
                  </Link>
                ) : null}
                <Button
                  size="small"
                  loading={isLoading(`run-${record.id}`)}
                  disabled={record.status !== 'APPROVED' || !can('etl:run_full')}
                  onClick={() => record.id && onRun(record.id)}
                >
                  全量运行
                </Button>
                <Button
                  size="small"
                  loading={isLoading(`preview-${record.id}`)}
                  onClick={() => onPreview(record)}
                >
                  预览
                </Button>
                <Popconfirm title="确认删除?" onConfirm={() => record.id && onDelete(record.id)}>
                  <Button size="small" danger loading={isLoading(`delete-${record.id}`)}>删除</Button>
                </Popconfirm>
              </Space>
            ),
          },
        ]}
        scroll={{ x: 1100 }}
      />

      <Modal
        title="AI 规划 · 生成数据清洗 DAG"
        open={aiOpen}
        onOk={onAiGenerate}
        confirmLoading={isLoading('ai-draft')}
        onCancel={() => !isLoading('ai-draft') && setAiOpen(false)}
        width={560}
        destroyOnClose
      >
        <Form form={aiForm} layout="vertical">
          <Form.Item name="name" label="流程名称"><Input placeholder="可选" /></Form.Item>
          <Form.Item
            name="message"
            label="清洗目标（提示词）"
            rules={[{ required: true, message: '请描述清洗与分层目标' }]}
          >
            <Input.TextArea rows={4} placeholder="例如：从 ODS 订单表清洗到 DWD，统一金额口径，再汇总到 DWS 日销售" />
          </Form.Item>
          <Form.Item name="datasetIds" label="输入数据集（可多选）">
            <Select mode="multiple" allowClear optionFilterProp="label" options={datasetOptions} />
          </Form.Item>
        </Form>
      </Modal>

      <Drawer
        title={
          previewDrawer.flowName
            ? `预览 · ${previewDrawer.flowName}`
            : `预览 · 流程 #${previewDrawer.flowId ?? ''}`
        }
        placement="right"
        width={480}
        open={previewDrawer.open}
        onClose={closePreviewDrawer}
        destroyOnClose
        extra={
          previewDrawer.flowId != null ? (
            <Link to={`/etl/flows/${previewDrawer.flowId}`}>
              <Button type="link" size="small" style={{ padding: 0 }}>
                打开画布
              </Button>
            </Link>
          ) : null
        }
      >
        {isLoading(`preview-${previewDrawer.flowId ?? ''}`) && !previewDrawer.preview ? (
          <div style={{ textAlign: 'center', padding: 48 }}>
            <Spin tip="正在执行预览链路…" />
          </div>
        ) : previewDrawer.preview ? (
          <EtlPreviewRunChain preview={previewDrawer.preview} />
        ) : (
          <Typography.Text type="secondary">暂无预览数据</Typography.Text>
        )}
      </Drawer>
    </div>
  )
}