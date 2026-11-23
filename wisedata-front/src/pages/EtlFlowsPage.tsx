import { Button, Popconfirm, Space, Table, Tag, message } from 'antd'
import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { etlApi } from '../api'
import type { EtlFlow, PreviewResult } from '../api/types'
import { useAsyncAction } from '../hooks/useAsyncAction'
import { useCapabilities } from '../hooks/useCapabilities'

export default function EtlFlowsPage() {
  const [list, setList] = useState<EtlFlow[]>([])
  const [loading, setLoading] = useState(false)
  const [preview, setPreview] = useState<PreviewResult | null>(null)
  const navigate = useNavigate()
  const { withLoading, isLoading } = useAsyncAction()
  const { can } = useCapabilities()

  const load = async () => {
    setLoading(true)
    try {
      setList(await etlApi.listFlows())
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    load()
  }, [])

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

  return (
    <div>
      <Space style={{ marginBottom: 16 }}>
        <h2 style={{ margin: 0 }}>ETL 流程</h2>
        <Button type="primary" onClick={() => navigate('/etl/flows/new')}>新建流程</Button>
      </Space>
      <Table
        rowKey="id"
        loading={loading}
        dataSource={list}
        columns={[
          { title: 'ID', dataIndex: 'id', width: 70 },
          { title: '名称', dataIndex: 'name' },
          { title: '状态', dataIndex: 'status', render: (s) => s ? <Tag>{s}</Tag> : <Tag>DRAFT</Tag> },
          { title: '版本', dataIndex: 'version' },
          { title: '输出数据集', dataIndex: 'outputDatasetId' },
          { title: '描述', dataIndex: 'description', ellipsis: true },
          {
            title: '启用',
            dataIndex: 'enabled',
            render: (v) => (v ? <Tag color="green">是</Tag> : <Tag>否</Tag>),
          },
          {
            title: '操作',
            width: 340,
            render: (_, record) => (
              <Space wrap>
                <Link to={`/etl/flows/${record.id}`}><Button size="small">编辑</Button></Link>
                <Link to={`/etl/flows/${record.id}/graph`}><Button size="small">画布</Button></Link>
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
      />

      {preview && (
        <div style={{ marginTop: 24 }}>
          <h3>预览结果 (Job #{preview.jobRunId})</h3>
          {preview.chain.map((node) => (
            <div key={node.nodeKey} style={{ marginBottom: 16, padding: 12, border: '1px solid #eee', borderRadius: 8 }}>
              <Space>
                <strong>{node.nodeKey}</strong>
                <Tag>{node.status}</Tag>
                <span>行数: {node.rowCount}</span>
              </Space>
              <div style={{ marginTop: 8, fontSize: 12, color: '#666' }}>列: {node.columns?.join(', ')}</div>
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
