import { Alert, Card, Empty, Spin, Table, Typography } from 'antd'
import type { EtlNodeSchemaLineage } from '../../api/types'

type Props = {
  lineage?: EtlNodeSchemaLineage | null
  loading?: boolean
  cyclicMessage?: string | null
}

export default function EtlNodeSchemaLineagePanel({ lineage, loading, cyclicMessage }: Props) {
  if (loading) {
    return (
      <Card size="small" title="字段血缘" style={{ marginBottom: 12 }}>
        <Spin size="small" />
      </Card>
    )
  }
  if (cyclicMessage) {
    return (
      <Card size="small" title="字段血缘" style={{ marginBottom: 12 }}>
        <Alert type="warning" showIcon message={cyclicMessage} />
      </Card>
    )
  }
  if (!lineage) {
    return (
      <Card size="small" title="字段血缘" style={{ marginBottom: 12 }}>
        <Typography.Text type="secondary" style={{ fontSize: 12 }}>
          选择节点后展示各路上游字段与本节点产出字段（按画布结构推演）。
        </Typography.Text>
      </Card>
    )
  }

  const columnTable = (cols: { name: string; type?: string }[]) => (
    <Table
      size="small"
      pagination={false}
      showHeader={cols.length > 0}
      locale={{ emptyText: '暂无字段（请配置 INPUT 数据集或完善上游节点）' }}
      rowKey="name"
      columns={[
        { title: '字段', dataIndex: 'name', ellipsis: true },
        { title: '类型', dataIndex: 'type', width: 88, render: (t: string) => t || 'STRING' },
      ]}
      dataSource={cols}
    />
  )

  return (
    <Card size="small" title="字段血缘" style={{ marginBottom: 12 }}>
      {lineage.inputs?.length ? (
        lineage.inputs.map((inp) => (
          <div key={inp.nodeKey} style={{ marginBottom: 12 }}>
            <Typography.Text strong style={{ fontSize: 12 }}>
              上游 · {inp.nodeName || inp.nodeKey}
            </Typography.Text>
            <div style={{ marginTop: 4 }}>{columnTable(inp.columns ?? [])}</div>
          </div>
        ))
      ) : (
        <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="无连线上游" style={{ marginBottom: 8 }} />
      )}
      <Typography.Text strong style={{ fontSize: 12 }}>
        本节点产出
      </Typography.Text>
      <div style={{ marginTop: 4 }}>{columnTable(lineage.outputs ?? [])}</div>
    </Card>
  )
}