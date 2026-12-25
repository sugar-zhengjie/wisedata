import { Button, Table, Tag } from 'antd'
import { useEffect, useState } from 'react'
import { pillarsApi } from '../api'
import { usePagedList } from '../hooks/usePagedList'

export default function SecurityGuardPage() {
  const [matrix, setMatrix] = useState<Record<string, unknown>[]>([])
  const { records: pending, loading, pagination, reload } = usePagedList((page, size) =>
    pillarsApi.pagePendingConfirmations({ page, size }),
  )

  useEffect(() => {
    pillarsApi.owaspMatrix().then(setMatrix)
  }, [])

  const refresh = () => {
    pillarsApi.owaspMatrix().then(setMatrix)
    reload()
  }

  return (
    <div>
      <h2>Agent 安全防护</h2>
      <Table
        rowKey="id"
        dataSource={matrix}
        columns={[
          { title: '风险', dataIndex: 'id' },
          { title: '名称', dataIndex: 'name' },
          { title: '控制措施', dataIndex: 'control' },
          {
            title: '状态',
            dataIndex: 'implemented',
            render: (v) => (v ? <Tag color="green">已覆盖</Tag> : <Tag>规划中</Tag>),
          },
        ]}
      />
      <h3 style={{ marginTop: 32 }}>待人工确认（三要素）</h3>
      <Table
        rowKey="id"
        loading={loading}
        dataSource={pending}
        pagination={pagination}
        columns={[
          { title: 'ID', dataIndex: 'id' },
          { title: 'Session', dataIndex: 'sessionId' },
          { title: '摘要', dataIndex: 'riskSummary' },
          {
            title: '操作',
            render: (_, row) => (
              <>
                <Button size="small" onClick={() => pillarsApi.decideConfirmation(Number(row.id), true).then(refresh)}>
                  批准
                </Button>
                <Button size="small" danger style={{ marginLeft: 8 }} onClick={() => pillarsApi.decideConfirmation(Number(row.id), false).then(refresh)}>
                  拒绝
                </Button>
              </>
            ),
          },
        ]}
      />
    </div>
  )
}