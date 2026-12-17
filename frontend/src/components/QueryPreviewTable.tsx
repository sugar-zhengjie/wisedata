import { Table } from 'antd'
import type { ColumnSchema, QueryResult } from '../api/types'

interface Props {
  data?: QueryResult
  loading?: boolean
  maxRows?: number
}

export default function QueryPreviewTable({ data, loading, maxRows = 100 }: Props) {
  const columns = (data?.columns || []).map((col: ColumnSchema | string) => {
    const name = typeof col === 'string' ? col : col.name
    const title =
      typeof col === 'string' ? col : (col.comment?.trim() ? col.comment.trim() : name)
    return {
      title,
      dataIndex: name,
      key: name,
      ellipsis: true,
      render: (v: unknown) => (v == null ? '' : String(v)),
    }
  })

  const rows = (data?.rows || []).slice(0, maxRows).map((row, i) => ({ ...row, _key: i }))

  return (
    <Table
      size="small"
      loading={loading}
      columns={columns}
      dataSource={rows}
      rowKey="_key"
      scroll={{ x: 'max-content' }}
      pagination={{ pageSize: 20, showSizeChanger: true }}
    />
  )
}
