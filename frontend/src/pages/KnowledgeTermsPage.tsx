import { Alert, Button, Form, Input, Modal, Popconfirm, Select, Space, Switch, Table, message } from 'antd'
import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { datasetApi, knowledgeApi, platformJobApi, semanticApi } from '../api'
import type { BizKnowledgeTerm, DsDataset, KnowledgeTermRequest, SemMetric } from '../api/types'
import { useAsyncAction } from '../hooks/useAsyncAction'
import ListKeywordSearch from '../components/ListKeywordSearch'
import { useDebouncedValue } from '../hooks/useDebouncedValue'
import { useListBatchDelete } from '../hooks/useListBatchDelete'
import { usePagedList } from '../hooks/usePagedList'

const TERMINAL_JOB = new Set(['SUCCESS', 'FAILED'])
const POLL_MS = 2000
const POLL_MAX = 900

export default function KnowledgeTermsPage() {
  const [listKeyword, setListKeyword] = useState('')
  const debouncedListKeyword = useDebouncedValue(listKeyword)
  const { records, loading, pagination, reload } = usePagedList(
    (page, size) => knowledgeApi.pageTerms({ page, size, keyword: debouncedListKeyword || undefined }),
    [debouncedListKeyword],
  )
  const [datasets, setDatasets] = useState<DsDataset[]>([])
  const [metrics, setMetrics] = useState<SemMetric[]>([])
  const [open, setOpen] = useState(false)
  const [searchQ, setSearchQ] = useState('')
  const [searchResult, setSearchResult] = useState<{ text: string }[]>([])
  const [reindexBanner, setReindexBanner] = useState<{ jobId: number; text: string; done?: boolean } | null>(null)
  const reindexPollStop = useRef(false)
  const [form] = Form.useForm<KnowledgeTermRequest>()
  const { withLoading, isLoading } = useAsyncAction()
  const { rowSelection, batchDeleteToolbar } = useListBatchDelete<BizKnowledgeTerm>({
    onDeleteOne: (id) => knowledgeApi.deleteTerm(id),
    onAfter: reload,
    resetDeps: [debouncedListKeyword],
  })

  const dismissReindexBanner = () => {
    reindexPollStop.current = true
    setReindexBanner(null)
  }

  const pollTermReindexJob = async (jobId: number) => {
    reindexPollStop.current = false
    setReindexBanner({ jobId, text: '术语向量化已提交，后台执行中…' })
    try {
      for (let i = 0; i < POLL_MAX; i++) {
        if (reindexPollStop.current) {
          return
        }
        await new Promise((r) => setTimeout(r, POLL_MS))
        if (reindexPollStop.current) {
          return
        }
        const job = await platformJobApi.get(jobId)
        const progress = job.errorMsg || job.status || '处理中'
        if (reindexPollStop.current) {
          return
        }
        const done = job.status != null && TERMINAL_JOB.has(job.status)
        setReindexBanner({ jobId, text: progress, done })
        if (done) {
          if (!reindexPollStop.current) {
            if (job.status === 'SUCCESS') {
              message.success(progress)
            } else {
              message.warning(progress)
            }
            reload()
            setReindexBanner(null)
          }
          return
        }
      }
      if (!reindexPollStop.current) {
        setReindexBanner({
          jobId,
          text: '耗时较长，任务仍在后台执行，可在「平台作业」查看',
          done: true,
        })
      }
    } catch {
      if (!reindexPollStop.current) {
        message.error('查询作业进度失败')
        setReindexBanner(null)
      }
    }
  }

  useEffect(() => {
    return () => {
      reindexPollStop.current = true
    }
  }, [])

  useEffect(() => {
    void Promise.all([datasetApi.listWarehouse(), semanticApi.listPublishedMetrics()]).then(([ds, published]) => {
      setDatasets(ds)
      setMetrics(published)
    })
  }, [])

  const openEdit = (record?: BizKnowledgeTerm) => {
    form.resetFields()
    if (record) {
      form.setFieldsValue(record)
    } else {
      form.setFieldsValue({ agentId: 'etl', enabled: true, targetType: 'COLUMN', priority: 0 })
    }
    setOpen(true)
  }

  const onSave = () => withLoading('modal-save', async () => {
    await knowledgeApi.saveTerm(await form.validateFields())
    setOpen(false)
    reload()
  }, { successMessage: '保存成功' })

  const onSearch = () => {
    if (!searchQ.trim()) return
    withLoading('search', async () => {
      const docs = await knowledgeApi.searchTerms(searchQ)
      setSearchResult(docs.map((d) => ({ text: d.text })))
    })
  }

  const onDelete = (id: number) => withLoading(`delete-${id}`, async () => {
    await knowledgeApi.deleteTerm(id)
    reload()
  }, { successMessage: '删除成功' })

  const onRevectorizeAll = () => withLoading('revectorize-all', async () => {
    return knowledgeApi.revectorizeAllTerms()
  }, {
    onSuccess: (res) => {
      void pollTermReindexJob(res.jobId)
    },
  })

  return (
    <div>
      {reindexBanner && (
        <Alert
          style={{ marginBottom: 16 }}
          type={reindexBanner.done ? 'success' : 'info'}
          showIcon
          closable
          onClose={dismissReindexBanner}
          message="术语向量化"
          description={
            <Space direction="vertical" size={4} style={{ width: '100%' }}>
              <span>{reindexBanner.text}</span>
              <Space wrap>
                <Link to="/platform/jobs">打开平台作业</Link>
                <Button size="small" type="link" onClick={dismissReindexBanner}>
                  关闭提示（任务继续在后台执行）
                </Button>
              </Space>
            </Space>
          }
        />
      )}
      <Space style={{ marginBottom: 16 }} wrap>
        <h2 style={{ margin: 0 }}>业务术语</h2>
        <Button type="primary" onClick={() => openEdit()}>新建</Button>
        <Popconfirm
          title="重新向量化"
          description="异步执行：每批 10 条并限流，避免嵌入 API 429。进度见「平台作业」。"
          onConfirm={onRevectorizeAll}
        >
          <Button loading={isLoading('revectorize-all')}>重新向量化</Button>
        </Popconfirm>
        <Link to="/platform/jobs">平台作业</Link>
        <ListKeywordSearch
          value={listKeyword}
          onChange={setListKeyword}
          placeholder="列表筛选：术语、定义…"
          width={240}
        />
        <Input.Search
          placeholder="向量语义检索"
          value={searchQ}
          onChange={(e) => setSearchQ(e.target.value)}
          onSearch={onSearch}
          loading={isLoading('search')}
          style={{ width: 240 }}
        />
        {batchDeleteToolbar}
      </Space>

      {searchResult.length > 0 && (
        <div style={{ marginBottom: 16, padding: 12, background: '#fafafa', borderRadius: 8 }}>
          <strong>检索结果:</strong>
          <ul>{searchResult.map((r, i) => <li key={i}>{r.text}</li>)}</ul>
        </div>
      )}

      <Table
        rowKey="id"
        loading={loading}
        dataSource={records}
        pagination={pagination}
        scroll={{ x: 1000 }}
        rowSelection={rowSelection}
        columns={[
          { title: 'ID', dataIndex: 'id', width: 70 },
          { title: '术语', dataIndex: 'term' },
          { title: '定义', dataIndex: 'definition', ellipsis: true },
          { title: '同义词', dataIndex: 'synonyms', ellipsis: true },
          { title: '类型', dataIndex: 'targetType', width: 90 },
          { title: '指标', dataIndex: 'metricCode', width: 120 },
          { title: '数据集ID', dataIndex: 'datasetId' },
          { title: '字段', dataIndex: 'columnName' },
          { title: '表', dataIndex: 'tableName' },
          {
            title: '操作',
            width: 140,
            render: (_, record) => (
              <Space>
                <Button size="small" onClick={() => openEdit(record)}>编辑</Button>
                <Popconfirm title="确认删除?" onConfirm={() => record.id && onDelete(record.id)}>
                  <Button size="small" danger loading={isLoading(`delete-${record.id}`)}>删除</Button>
                </Popconfirm>
              </Space>
            ),
          },
        ]}
      />

      <Modal
        title="业务术语"
        open={open}
        onOk={onSave}
        confirmLoading={isLoading('modal-save')}
        onCancel={() => !isLoading('modal-save') && setOpen(false)}
        maskClosable={!isLoading('modal-save')}
        width={640}
      >
        <Form form={form} layout="vertical">
          <Form.Item name="id" hidden><Input /></Form.Item>
          <Form.Item name="term" label="术语" rules={[{ required: true }]}><Input /></Form.Item>
          <Form.Item name="definition" label="定义" rules={[{ required: true }]}><Input.TextArea rows={3} /></Form.Item>
          <Form.Item name="synonyms" label="同义词"><Input placeholder="逗号分隔" /></Form.Item>
          <Space style={{ width: '100%' }} align="start" wrap>
            <Form.Item name="targetType" label="消解类型" rules={[{ required: true }]}>
              <Select
                options={[
                  { value: 'COLUMN', label: '字段 COLUMN' },
                  { value: 'METRIC', label: '指标 METRIC' },
                ]}
              />
            </Form.Item>
            <Form.Item name="priority" label="优先级"><Input type="number" /></Form.Item>
            <Form.Item name="metricCode" label="指标编码（METRIC）">
              <Select
                allowClear
                showSearch
                optionFilterProp="label"
                options={metrics.map((m) => ({
                  value: m.code,
                  label: `${m.name} (${m.code})`,
                }))}
              />
            </Form.Item>
          </Space>
          <Space style={{ width: '100%' }} align="start">
            <Form.Item name="datasetId" label="映射数据集" style={{ flex: 1 }}>
              <Select allowClear showSearch optionFilterProp="label"
                options={datasets.map((d) => ({ value: d.id, label: `${d.name} (${d.code})` }))} />
            </Form.Item>
            <Form.Item name="columnName" label="映射字段" style={{ flex: 1 }}><Input /></Form.Item>
            <Form.Item name="tableName" label="映射表" style={{ flex: 1 }}><Input /></Form.Item>
          </Space>
          <Form.Item name="agentId" label="Agent ID"><Input /></Form.Item>
          <Form.Item name="enabled" label="启用" valuePropName="checked"><Switch /></Form.Item>
        </Form>
      </Modal>
    </div>
  )
}