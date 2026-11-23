import { Table, Tag } from 'antd'
import { useEffect, useState } from 'react'
import { platformJobApi } from '../api'
import type { PlatformJob } from '../api/types'

export default function PlatformJobsPage() {
  const [data, setData] = useState<PlatformJob[]>([])

  useEffect(() => {
    platformJobApi.list().then(setData)
  }, [])

  return (
    <Table
      rowKey="id"
      dataSource={data}
      columns={[
        { title: 'ID', dataIndex: 'id' },
        { title: '类型', dataIndex: 'jobType' },
        { title: '状态', dataIndex: 'status', render: (s) => <Tag>{s}</Tag> },
        { title: 'Ref', render: (_, r) => `${r.refType ?? ''}:${r.refId ?? ''}` },
        { title: 'Session', dataIndex: 'sessionId' },
      ]}
    />
  )
}