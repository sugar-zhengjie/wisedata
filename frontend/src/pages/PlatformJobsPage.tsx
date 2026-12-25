import { Table, Tag } from 'antd'
import { useEffect } from 'react'
import { platformJobApi } from '../api'
import type { PlatformJob } from '../api/types'
import { usePagedList } from '../hooks/usePagedList'

const JOB_TYPE_LABEL: Record<string, string> = {
  ETL_FLOW: 'ETL 流程运行',
  VOLUME_INGEST: 'Volume 入库',
  EXTERNAL_SYNC: '外部同步',
  SEMANTIC_PUBLISH: '语义发布',
  TERM_REVECTORIZE: '术语向量化',
}

const STATUS_LABEL: Record<string, string> = {
  PENDING: '等待中',
  RUNNING: '执行中',
  SUCCESS: '成功',
  FAILED: '失败',
}

function statusColor(status?: string) {
  switch (status) {
    case 'SUCCESS':
      return 'green'
    case 'FAILED':
      return 'red'
    case 'RUNNING':
      return 'processing'
    default:
      return 'default'
  }
}

export default function PlatformJobsPage() {
  const { records, loading, pagination, reload } = usePagedList((page, size) => platformJobApi.page({ page, size }))

  useEffect(() => {
    const timer = window.setInterval(() => {
      void reload()
    }, 5000)
    return () => window.clearInterval(timer)
  }, [reload])

  return (
    <>
    <h2 style={{ marginBottom: 16 }}>平台作业</h2>
    <Table
      rowKey="id"
      loading={loading}
      dataSource={records}
      pagination={pagination}
      columns={[
        { title: 'ID', dataIndex: 'id', width: 70 },
        {
          title: '类型',
          dataIndex: 'jobType',
          width: 140,
          render: (t: string) => JOB_TYPE_LABEL[t] ?? t,
        },
        {
          title: '状态',
          dataIndex: 'status',
          width: 100,
          render: (s: string) => (
            <Tag color={statusColor(s)}>{STATUS_LABEL[s] ?? s}</Tag>
          ),
        },
        {
          title: '进度 / 结果',
          dataIndex: 'errorMsg',
          ellipsis: true,
          render: (msg: string | undefined) => msg || '—',
        },
        { title: '关联', width: 120, render: (_, r: PlatformJob) => `${r.refType ?? ''}:${r.refId ?? ''}` },
        { title: '创建时间', dataIndex: 'createdAt', width: 180 },
        { title: '完成时间', dataIndex: 'finishedAt', width: 180 },
      ]}
    />
    </>
  )
}