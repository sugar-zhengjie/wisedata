import { Button, Descriptions, Drawer, Select, Space, Table, Tag } from 'antd'
import { useEffect, useState } from 'react'
import { etlApi } from '../api'
import type { EtlFlow, EtlNodeRun, JobDetailResponse } from '../api/types'
import { useAsyncAction } from '../hooks/useAsyncAction'
import { usePagedList } from '../hooks/usePagedList'
import { formatDateTime } from '../utils/formatDateTime'

const statusColor: Record<string, string> = {
  SUCCESS: 'green',
  RUNNING: 'blue',
  FAILED: 'red',
  CANCELLED: 'orange',
  PENDING: 'default',
  SKIPPED: 'default',
  REUSED: 'cyan',
}

export default function EtlJobsPage() {
  const [flows, setFlows] = useState<EtlFlow[]>([])
  const [flowId, setFlowId] = useState<number>()
  const { records, loading, pagination, reload } = usePagedList(
    (page, size) => etlApi.pageJobs({ flowId, page, size }),
    [flowId],
  )
  const [detail, setDetail] = useState<JobDetailResponse | null>(null)
  const [drawerOpen, setDrawerOpen] = useState(false)
  const { withLoading, isLoading } = useAsyncAction()

  useEffect(() => {
    etlApi.listFlows().then(setFlows)
  }, [])

  useEffect(() => {
    const running = records.some((r) => r.status === 'RUNNING' || r.status === 'PENDING')
    if (!running) return
    const t = window.setInterval(() => reload(), 4000)
    return () => window.clearInterval(t)
  }, [records, reload])

  const showDetail = (runId: number) => withLoading(`detail-${runId}`, async () => {
    setDetail(await etlApi.getJob(runId))
    setDrawerOpen(true)
  })

  const onCancelJob = (runId: number) => withLoading(`cancel-${runId}`, async () => {
    await etlApi.cancelJob(runId)
    reload()
  }, { successMessage: '已取消' })

  const onRefresh = () => withLoading('refresh', async () => reload())

  return (
    <div>
      <Space style={{ marginBottom: 16 }}>
        <h2 style={{ margin: 0 }}>ETL 作业</h2>
        <Select
          allowClear
          placeholder="按流程筛选"
          style={{ width: 240 }}
          value={flowId}
          onChange={setFlowId}
          options={flows.map((f) => ({ value: f.id, label: f.name }))}
        />
        <Button loading={isLoading('refresh')} onClick={onRefresh}>刷新</Button>
      </Space>

      <Table
        rowKey="id"
        loading={loading}
        dataSource={records}
        pagination={pagination}
        columns={[
          { title: 'ID', dataIndex: 'id', width: 70 },
          { title: '流程ID', dataIndex: 'flowId' },
          { title: '模式', dataIndex: 'runMode' },
          {
            title: '状态',
            dataIndex: 'status',
            render: (v) => <Tag color={statusColor[v] || 'default'}>{v}</Tag>,
          },
          { title: '触发者', dataIndex: 'triggerBy' },
          {
            title: '创建时间',
            dataIndex: 'createdAt',
            width: 168,
            render: (v: string | undefined) => formatDateTime(v),
          },
          { title: '开始', dataIndex: 'startedAt' },
          { title: '结束', dataIndex: 'finishedAt' },
          { title: '错误', dataIndex: 'errorMsg', ellipsis: true },
          {
            title: '操作',
            width: 160,
            render: (_, record) => (
              <Space>
                <Button
                  size="small"
                  loading={isLoading(`detail-${record.id}`)}
                  onClick={() => record.id && showDetail(record.id)}
                >
                  详情
                </Button>
                {record.status === 'RUNNING' && (
                  <Button
                    size="small"
                    danger
                    loading={isLoading(`cancel-${record.id}`)}
                    onClick={() => record.id && onCancelJob(record.id)}
                  >
                    取消
                  </Button>
                )}
              </Space>
            ),
          },
        ]}
      />

      <Drawer title="作业详情" width={720} open={drawerOpen} onClose={() => setDrawerOpen(false)}>
        {detail && (
          <>
            <Descriptions column={2} bordered size="small" style={{ marginBottom: 16 }}>
              <Descriptions.Item label="Job ID">{detail.jobRun.id}</Descriptions.Item>
              <Descriptions.Item label="状态">{detail.jobRun.status}</Descriptions.Item>
              <Descriptions.Item label="模式">{detail.jobRun.runMode}</Descriptions.Item>
              <Descriptions.Item label="触发者">{detail.jobRun.triggerBy}</Descriptions.Item>
              <Descriptions.Item label="创建时间">{formatDateTime(detail.jobRun.createdAt)}</Descriptions.Item>
              <Descriptions.Item label="错误" span={2}>{detail.jobRun.errorMsg || '-'}</Descriptions.Item>
            </Descriptions>
            <Table
              rowKey="id"
              size="small"
              dataSource={detail.nodeRuns}
              pagination={false}
              expandable={{
                expandedRowRender: (record: EtlNodeRun) => (
                  <div>
                    {record.normalizedQuery && (
                      <div style={{ marginBottom: 8 }}>
                        <strong>规范化查询:</strong>
                        <pre style={{ background: '#fafafa', padding: 8, maxHeight: 200, overflow: 'auto' }}>{record.normalizedQuery}</pre>
                      </div>
                    )}
                    {record.errorLog && <div style={{ color: 'red' }}>{record.errorLog}</div>}
                  </div>
                ),
              }}
              columns={[
                { title: '节点', dataIndex: 'nodeKey' },
                { title: '状态', dataIndex: 'status', render: (v) => <Tag color={statusColor[v]}>{v}</Tag> },
                { title: '行数', dataIndex: 'rowCount' },
                { title: '开始', dataIndex: 'startedAt' },
                { title: '结束', dataIndex: 'finishedAt' },
              ]}
            />
          </>
        )}
      </Drawer>
    </div>
  )
}
