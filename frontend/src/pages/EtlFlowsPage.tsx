import {
  Alert,
  Button,
  Collapse,
  Form,
  Input,
  Modal,
  Popconfirm,
  Select,
  Space,
  Table,
  Tabs,
  Tag,
  message,
} from 'antd'
import { useEffect, useMemo, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { datasetApi, etlApi } from '../api'
import type { DsDataset, EtlFlow, PreviewResult } from '../api/types'
import { resolveEtlFlowOrigin } from '../api/types'
import { useAsyncAction } from '../hooks/useAsyncAction'
import { useCapabilities } from '../hooks/useCapabilities'

type OriginTab = 'all' | 'cleaning' | 'workflow_spawn'

export default function EtlFlowsPage() {
  const [list, setList] = useState<EtlFlow[]>([])
  const [datasets, setDatasets] = useState<DsDataset[]>([])
  const [loading, setLoading] = useState(false)
  const [preview, setPreview] = useState<PreviewResult | null>(null)
  const [originTab, setOriginTab] = useState<OriginTab>('cleaning')
  const [aiOpen, setAiOpen] = useState(false)
  const [aiForm] = Form.useForm<{ name?: string; message: string; datasetIds?: number[] }>()
  const navigate = useNavigate()
  const { withLoading, isLoading } = useAsyncAction()
  const { can } = useCapabilities()

  const load = async () => {
    setLoading(true)
    try {
      const [flows, ds] = await Promise.all([etlApi.listFlows(), datasetApi.listWarehouse()])
      setList(flows)
      setDatasets(ds)
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    load()
  }, [])

  const filteredList = useMemo(() => {
    if (originTab === 'all') return list
    return list.filter((f) => resolveEtlFlowOrigin(f) === originTab)
  }, [list, originTab])

  const onRun = (id: number) => withLoading(`run-${id}`, async () => {
    const job = await etlApi.runFlow(id)
    message.success(`作业 #${job.id} 已启动: ${job.status}`)
  })

  const onPreview = (id: number) => withLoading(`preview-${id}`, async () => {
    setPreview(await etlApi.previewFlow(id))
  }, { successMessage: '预览完成' })

  const onDelete = (id: number) => withLoading(`delete-${id}`, async () => {
    await etlApi.deleteFlow(id)
    await load()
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
        <Link to="/workbench"><Button type="link">问数 Workflow → 慧数助手</Button></Link>
      </Space>

      <Collapse
        bordered={false}
        size="small"
        style={{ marginBottom: 16 }}
        items={[
          {
            key: 'scope',
            label: 'ETL 清洗 vs 问数 Workflow（区别说明）',
            children: (
              <Alert
                type="info"
                showIcon
                message="不要混用两种编排"
                description={
                  <>
                    <strong>本页（ETL / 数据清洗）</strong>：面向数仓分层的清洗 DAG。你输入提示词 + 可选多个数据集，
                    规划器生成 <strong>ETL 流程图</strong>，节点可配置 Prompt、输出层（DWD/DWS…）与输出 code，跑通后写入数仓并注册数据集。
                    <br />
                    <strong>慧数助手（问数 Workflow）</strong>：智能问数全过程（规划 → 澄清 → 可能触发建仓 → 审批 → 跑 ETL → 自动续跑问数）。
                    其中的 ETL 只是 Workflow 里的一个环节，会在列表里标记为「问数衍生」。
                  </>
                }
              />
            ),
          },
        ]}
      />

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

      <Table
        rowKey="id"
        loading={loading}
        dataSource={filteredList}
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
          { title: '状态', dataIndex: 'status', render: (s) => (s ? <Tag>{s}</Tag> : <Tag>DRAFT</Tag>) },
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
                <Button
                  size="small"
                  disabled={!can('etl:submit')}
                  loading={isLoading(`submit-${record.id}`)}
                  onClick={() => record.id && void withLoading(`submit-${record.id}`, async () => {
                    await etlApi.submitFlow(record.id!)
                    await load()
                    message.success('已提交审批')
                  })}
                >
                  提交审批
                </Button>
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
                  onClick={() => record.id && onPreview(record.id)}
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
        <Alert
          type="warning"
          showIcon
          style={{ marginBottom: 16 }}
          message="仅生成 ETL 清洗图"
          description="此处不会启动问数 Workflow。完整问数请使用「慧数助手」。"
        />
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

      {preview && (
        <div style={{ marginTop: 24 }}>
          <h3>预览结果 (Job #{preview.jobRunId})</h3>
          {preview.chain.map((node) => (
            <div key={node.nodeKey} style={{ marginBottom: 16, padding: 12, border: '1px solid #eee', borderRadius: 8 }}>
              <Space wrap>
                <strong>{node.nodeName || node.nodeKey}</strong>
                <Tag color={node.status === 'FAILED' ? 'red' : node.status === 'REUSED' ? 'cyan' : 'default'}>
                  {node.status}
                </Tag>
                <span>行数: {node.rowCount}</span>
              </Space>
              {node.runLog ? <div style={{ fontSize: 12, color: '#666' }}>{node.runLog}</div> : null}
              {node.errorLog ? (
                <pre style={{ fontSize: 12, color: '#cf1322', maxHeight: 120, overflow: 'auto' }}>{node.errorLog}</pre>
              ) : null}
              <div style={{ marginTop: 8, fontSize: 12, color: '#666' }}>
                列:{' '}
                {node.columns
                  ?.map((c) => (c.comment?.trim() ? c.comment.trim() : c.name))
                  .join(', ')}
              </div>
              <pre style={{ marginTop: 8, maxHeight: 120, overflow: 'auto', background: '#fafafa', padding: 8 }}>
                {JSON.stringify(node.sample?.slice(0, 3), null, 2)}
              </pre>
            </div>
          ))}
        </div>
      )}
    </div>
  )
}