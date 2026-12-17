import { Button, Form, Input, Modal, Popconfirm, Select, Space, Switch, Table, message } from 'antd'
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { datasetApi, knowledgeApi, platformJobApi } from '../api'
import type { BizKnowledgeTerm, DsDataset, KnowledgeTermRequest } from '../api/types'
import { useAsyncAction } from '../hooks/useAsyncAction'

const TERMINAL_JOB = new Set(['SUCCESS', 'FAILED'])

async function pollTermReindexJob(jobId: number) {
  const key = 'term-reindex'
  message.loading({ content: '术语向量化已提交…', key, duration: 0 })
  for (let i = 0; i < 900; i++) {
    await new Promise((r) => setTimeout(r, 2000))
    const job = await platformJobApi.get(jobId)
    const progress = job.errorMsg || job.status || '处理中'
    message.loading({ content: progress, key, duration: 0 })
    if (job.status && TERMINAL_JOB.has(job.status)) {
      if (job.status === 'SUCCESS') {
        message.success({ content: progress, key })
      } else {
        message.warning({ content: progress, key })
      }
      return
    }
  }
  message.warning({ content: '作业仍在执行，请到「平台作业」查看', key })
}

export default function KnowledgeTermsPage() {
  const [list, setList] = useState<BizKnowledgeTerm[]>([])
  const [datasets, setDatasets] = useState<DsDataset[]>([])
  const [loading, setLoading] = useState(false)
  const [open, setOpen] = useState(false)
  const [searchQ, setSearchQ] = useState('')
  const [searchResult, setSearchResult] = useState<{ text: string }[]>([])
  const [form] = Form.useForm<KnowledgeTermRequest>()
  const { withLoading, isLoading } = useAsyncAction()

  const load = async () => {
    setLoading(true)
    try {
      const [terms, ds] = await Promise.all([knowledgeApi.listTerms(), datasetApi.listWarehouse()])
      setList(terms)
      setDatasets(ds)
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    load()
  }, [])

  const openEdit = (record?: BizKnowledgeTerm) => {
    form.resetFields()
    if (record) {
      form.setFieldsValue(record)
    } else {
      form.setFieldsValue({ agentId: 'etl', enabled: true })
    }
    setOpen(true)
  }

  const onSave = () => withLoading('modal-save', async () => {
    await knowledgeApi.saveTerm(await form.validateFields())
    setOpen(false)
    await load()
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
    await load()
  }, { successMessage: '删除成功' })

  const onRevectorizeAll = () => withLoading('revectorize-all', async () => {
    const res = await knowledgeApi.revectorizeAllTerms()
  }, {
    onSuccess: (res) => {
      message.info(res.message)
      void pollTermReindexJob(res.jobId)
    },
  })

  return (
    <div>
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
        <Input.Search
          placeholder="向量检索术语"
          value={searchQ}
          onChange={(e) => setSearchQ(e.target.value)}
          onSearch={onSearch}
          loading={isLoading('search')}
          style={{ width: 280 }}
        />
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
        dataSource={list}
        scroll={{ x: 1000 }}
        columns={[
          { title: 'ID', dataIndex: 'id', width: 70 },
          { title: '术语', dataIndex: 'term' },
          { title: '定义', dataIndex: 'definition', ellipsis: true },
          { title: '同义词', dataIndex: 'synonyms', ellipsis: true },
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