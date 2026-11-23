import { Button, Table } from 'antd'
import { useEffect, useState } from 'react'
import { governanceApi } from '../api'
import type { GovApproval } from '../api/types'

export default function GovernanceApprovalsPage() {
  const [data, setData] = useState<GovApproval[]>([])

  const load = () => governanceApi.pendingApprovals().then(setData)

  useEffect(() => {
    load()
  }, [])

  return (
    <Table
      rowKey="id"
      dataSource={data}
      columns={[
        { title: 'ID', dataIndex: 'id' },
        { title: '类型', dataIndex: 'targetType' },
        { title: '目标', dataIndex: 'targetId' },
        { title: '状态', dataIndex: 'status' },
        {
          title: '操作',
          render: (_, row) => (
            <>
              <Button size="small" onClick={() => governanceApi.decide(row.id!, true).then(load)}>
                通过
              </Button>{' '}
              <Button size="small" danger onClick={() => governanceApi.decide(row.id!, false).then(load)}>
                驳回
              </Button>
            </>
          ),
        },
      ]}
    />
  )
}