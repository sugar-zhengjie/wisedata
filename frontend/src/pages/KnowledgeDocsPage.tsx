import { Alert, Button, Input, Progress, Select, Space, Table, Typography, Upload, message } from 'antd'
import type { UploadProps } from 'antd'
import { useEffect, useState } from 'react'
import { datasetApi, knowledgeApi, resolveBrowserFile } from '../api'
import type { AgentKnowledgeDoc, DsDataset } from '../api/types'
import { useAsyncAction } from '../hooks/useAsyncAction'

export default function KnowledgeDocsPage() {
  const [list, setList] = useState<AgentKnowledgeDoc[]>([])
  const [loading, setLoading] = useState(false)
  const [datasets, setDatasets] = useState<DsDataset[]>([])
  const [schemaQ, setSchemaQ] = useState('')
  const [schemaResult, setSchemaResult] = useState<{ text: string }[]>([])
  const [reindexId, setReindexId] = useState<number>()
  const [uploadPct, setUploadPct] = useState<number | null>(null)
  const [uploadPhase, setUploadPhase] = useState<'upload' | 'merge'>('upload')
  const { withLoading, isLoading } = useAsyncAction()

  const load = async () => {
    setLoading(true)
    try {
      const [docs, ds] = await Promise.all([knowledgeApi.listDocs(), datasetApi.listWarehouse()])
      setList(docs)
      setDatasets(ds)
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    load()
  }, [])

  const runDocUpload = async (raw: File | Blob) => {
    const file = resolveBrowserFile(raw)
    const large = file.size > 8 * 1024 * 1024
    await withLoading('upload', async () => {
      setUploadPct(0)
      const doc = await knowledgeApi.uploadDoc(file, 'etl', (pct, phase) => {
        setUploadPct(pct)
        setUploadPhase(phase)
      })
      setUploadPct(null)
      await load()
      if (doc.status === 'PROCESSING' || large) {
        message.success('文件已上传，正在后台解析并向量化，可稍后刷新查看状态')
      }
    }, { successMessage: large ? undefined : '上传并向量化完成' })
  }

  const customUpload: UploadProps['customRequest'] = (options) => {
    const { file, onSuccess, onError } = options
    runDocUpload(file as File)
      .then(() => onSuccess?.({}))
      .catch((err) => onError?.(err as Error))
  }

  const searchSchema = (value?: string) => {
    const q = (value ?? schemaQ).trim()
    if (!q) {
      message.warning('请输入 Schema 检索关键词')
      return
    }
    withLoading('search-schema', async () => {
      const docs = await knowledgeApi.searchSchema(q)
      setSchemaResult(docs.map((d) => ({ text: d.text })))
      if (docs.length === 0) {
        message.info('未命中向量，请确认已对该数据集执行「重建索引」且 EMBEDDING / 向量库可用')
      }
    })
  }

  const reindex = () => {
    if (!reindexId) {
      message.warning('请选择要重建的数据集')
      return
    }
    withLoading('reindex', async () => {
      await knowledgeApi.rebuildSchemaVectorIndex(reindexId)
    }, { successMessage: '表结构向量索引重建成功' })
  }

  return (
    <div>
      <Space style={{ marginBottom: 16 }} wrap>
        <h2 style={{ margin: 0 }}>知识文档</h2>
        <Upload
          customRequest={customUpload}
          showUploadList={false}
          accept=".txt,.md,.pdf,.doc,.docx"
          disabled={isLoading('upload')}
        >
          <Button type="primary" loading={isLoading('upload')}>上传文档</Button>
        </Upload>
      </Space>
      {uploadPct != null && (
        <Progress
          percent={uploadPct}
          style={{ marginBottom: 16, maxWidth: 480 }}
          status="active"
          format={() => (uploadPhase === 'merge' ? '合并文件…' : '上传分片…')}
        />
      )}

      <Table
        rowKey="id"
        loading={loading}
        dataSource={list}
        columns={[
          { title: 'ID', dataIndex: 'id', width: 70 },
          { title: '文件名', dataIndex: 'filename' },
          { title: 'Agent', dataIndex: 'agentId' },
          { title: '状态', dataIndex: 'status' },
          { title: '分块数', dataIndex: 'chunkCount' },
          { title: '上传时间', dataIndex: 'createdAt' },
        ]}
      />

      <div style={{ marginTop: 32 }}>
        <Typography.Title level={4} style={{ marginTop: 0 }}>Schema 向量</Typography.Title>
        <Alert
          type="info"
          showIcon
          style={{ marginBottom: 12 }}
          message="表结构语义检索"
          description={
            <>
              <strong>重建索引</strong>：把所选数据集的表名、字段名与注释写入 PostgreSQL 向量库（需已配置 EMBEDDING 与 pgvector）。
              保存数据集、CSV 导入时也会自动重建表结构向量索引。
              <br />
              <strong>搜索</strong>：在已向量化入库的 Schema 中做语义检索（调用 GET /api/knowledge/schema/search）。
            </>
          }
        />
        <Space wrap style={{ marginBottom: 12 }} align="start">
          <Input.Search
            placeholder="例如：订单金额、医学编码字段"
            value={schemaQ}
            onChange={(e) => setSchemaQ(e.target.value)}
            onSearch={(v) => searchSchema(v)}
            enterButton="搜索"
            loading={isLoading('search-schema')}
            style={{ width: 360 }}
          />
          <Select
            allowClear
            placeholder="选择数据集后重建表结构向量"
            style={{ width: 280 }}
            value={reindexId}
            options={datasets.filter((d) => d.id != null).map((d) => ({
              value: d.id as number,
              label: `#${d.id} ${d.code} (${d.layer ?? '-'})`,
            }))}
            onChange={(v) => setReindexId(v)}
          />
          <Button type="primary" loading={isLoading('reindex')} onClick={reindex}>
            重建表结构向量
          </Button>
        </Space>
        {schemaResult.length > 0 && (
          <ul>{schemaResult.map((r, i) => <li key={i}>{r.text}</li>)}</ul>
        )}
      </div>
    </div>
  )
}
