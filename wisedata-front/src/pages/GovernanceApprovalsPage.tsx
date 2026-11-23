import { Button, Space, Table } from 'antd'
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { governanceApi } from '../api'
import { useCapabilities } from '../hooks/useCapabilities'
import type { GovApproval } from '../api/types'

export default function GovernanceApprovalsPage() {
  const [data, setData] = useState<GovApproval[]>([])
  const { can } = useCapabilities()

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
        {
          title: '目标',
          dataIndex: 'targetId',
          render: (id, row) =>
            row.targetType === 'etl_flow' && id != null ? (
              <Link to={`/etl/flows/${id}`}>ETL 流程 #{id}</Link>
            ) : (
              id
            ),
        },
        { title: '状态', dataIndex: 'status' },
        {
          title: '操作',
          render: (_, row) => (
            <Space>
              <Button size="small" disabled={!can('governance:decide')} onClick={() => governanceApi.decide(row.id!, true).then(load)}>
                通过
              </Button>
              <Button size="small" danger disabled={!can('governance:decide')} onClick={() => governanceApi.decide(row.id!, false).then(load)}>
                驳回
              </Button>
            </Space>
          ),
        },
      ]}
    />
  )
}