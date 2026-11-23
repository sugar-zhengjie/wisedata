import { Button, Input, Space, Table, Upload, message } from 'antd'
import { useEffect, useState } from 'react'
import { knowledgeApi } from '../api'
import type { AgentKnowledgeDoc } from '../api/types'
import { useAsyncAction } from '../hooks/useAsyncAction'

export default function KnowledgeDocsPage() {
  const [list, setList] = useState<AgentKnowledgeDoc[]>([])
  const [loading, setLoading] = useState(false)
  const [schemaQ, setSchemaQ] = useState('')
  const [schemaResult, setSchemaResult] = useState<{ text: string }[]>([])
  const [reindexId, setReindexId] = useState('')
  const { withLoading, isLoading } = useAsyncAction()

  const load = async () => {
    setLoading(true)
    try {
      setList(await knowledgeApi.listDocs())
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    load()
  }, [])

  const upload = (file: File) => {
    withLoading('upload', async () => {
      await knowledgeApi.uploadDoc(file)
      await load()
    }, { successMessage: '上传成功' })
    return false
  }

  const searchSchema = () => {
    if (!schemaQ.trim()) return
    withLoading('search-schema', async () => {
      const docs = await knowledgeApi.searchSchema(schemaQ)
      setSchemaResult(docs.map((d) => ({ text: d.text })))
    })
  }

  const reindex = () => {
    const id = Number(reindexId)
    if (!id) {
      message.warning('请输入 datasetId')
      return
    }
    withLoading('reindex', async () => {
      await knowledgeApi.reindexSchema(id)
    }, { successMessage: 'Schema 向量重建成功' })
  }

  return (
    <div>
      <Space style={{ marginBottom: 16 }} wrap>
        <h2 style={{ margin: 0 }}>知识文档</h2>
        <Upload beforeUpload={upload} showUploadList={false} accept=".txt,.md,.pdf,.doc,.docx" disabled={isLoading('upload')}>
          <Button type="primary" loading={isLoading('upload')}>上传文档</Button>
        </Upload>
      </Space>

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
        <h3>Schema 向量</h3>
        <Space wrap style={{ marginBottom: 12 }}>
          <Input.Search
            placeholder="Schema 语义检索"
            value={schemaQ}
            onChange={(e) => setSchemaQ(e.target.value)}
            onSearch={searchSchema}
            loading={isLoading('search-schema')}
            style={{ width: 320 }}
          />
          <Input placeholder="datasetId" value={reindexId} onChange={(e) => setReindexId(e.target.value)} style={{ width: 120 }} />
          <Button loading={isLoading('reindex')} onClick={reindex}>重建索引</Button>
        </Space>
        {schemaResult.length > 0 && (
          <ul>{schemaResult.map((r, i) => <li key={i}>{r.text}</li>)}</ul>
        )}
      </div>
    </div>
  )
}
