import { Alert, Button, Space, Table, Tag, Typography, message } from 'antd'
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { etlApi, governanceApi } from '../api'
import { useCapabilities } from '../hooks/useCapabilities'
import type { EtlFlow, GovApproval } from '../api/types'
import { resolveEtlFlowOrigin } from '../api/types'

export default function GovernanceApprovalsPage() {
  const [pending, setPending] = useState<GovApproval[]>([])
  const [drafts, setDrafts] = useState<EtlFlow[]>([])
  const [submittingId, setSubmittingId] = useState<number | null>(null)
  const { can } = useCapabilities()

  const load = async () => {
    const [approvals, flows] = await Promise.all([
      governanceApi.pendingApprovals(),
      etlApi.listFlows(),
    ])
    setPending(approvals)
    setDrafts(
      flows.filter((f) => {
        const status = f.status ?? 'DRAFT'
        return status === 'DRAFT' || status === 'REJECTED'
      }),
    )
  }

  useEffect(() => {
    void load().catch(() => message.error('加载审批列表失败'))
  }, [])

  const submit = async (flowId: number) => {
    setSubmittingId(flowId)
    try {
      await etlApi.submitFlow(flowId)
      message.success(`流程 #${flowId} 已提交，可在下方待审批里通过`)
      await load()
    } catch (e) {
      message.error(e instanceof Error ? e.message : '提交审批失败')
    } finally {
      setSubmittingId(null)
    }
  }

  return (
    <Space direction="vertical" size={16} style={{ width: '100%' }}>
      <div>
        <Typography.Title level={4} style={{ marginBottom: 4 }}>
          治理审批
        </Typography.Title>
        <Typography.Text type="secondary">
          问数生成的 ETL 草案默认还是草稿，不会自动出现在待审批里。先提交，再点通过，然后回到画布做全量运行。
        </Typography.Text>
      </div>

      <Typography.Title level={5} style={{ margin: 0 }}>
        尚未提交
      </Typography.Title>
      {drafts.length === 0 ? (
        <Alert type="info" showIcon message="没有待提交的 ETL 草案" />
      ) : (
        <Table
          rowKey="id"
          dataSource={drafts}
          pagination={false}
          columns={[
            { title: '流程', dataIndex: 'id', width: 90, render: (id) => `#${id}` },
            { title: '名称', dataIndex: 'name', ellipsis: true },
            {
              title: '来源',
              width: 110,
              render: (_, row) =>
                resolveEtlFlowOrigin(row) === 'workflow_spawn' ? (
                  <Tag color="purple">问数衍生</Tag>
                ) : (
                  <Tag>数据清洗</Tag>
                ),
            },
            { title: '状态', dataIndex: 'status', width: 120, render: (s) => <Tag>{s ?? 'DRAFT'}</Tag> },
            {
              title: '操作',
              width: 220,
              render: (_, row) => (
                <Space>
                  <Link to={`/etl/flows/${row.id}`}>打开画布</Link>
                  <Button
                    size="small"
                    type="primary"
                    disabled={!can('etl:submit') || row.id == null}
                    loading={submittingId === row.id}
                    onClick={() => row.id != null && void submit(row.id)}
                  >
                    提交审批
                  </Button>
                </Space>
              ),
            },
          ]}
        />
      )}

      <Typography.Title level={5} style={{ margin: 0 }}>
        待审批
      </Typography.Title>
      {pending.length === 0 ? (
        <Alert type="info" showIcon message="还没有已提交的审批单。上面的草案提交后会出现在这里。" />
      ) : (
        <Table
          rowKey="id"
          dataSource={pending}
          pagination={false}
          columns={[
            { title: 'ID', dataIndex: 'id', width: 80 },
            { title: '类型', dataIndex: 'targetType', width: 120 },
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
            { title: '状态', dataIndex: 'status', width: 160 },
            {
              title: '操作',
              width: 180,
              render: (_, row) => (
                <Space>
                  <Button
                    size="small"
                    disabled={!can('governance:decide')}
                    onClick={() => governanceApi.decide(row.id!, true).then(load)}
                  >
                    通过
                  </Button>
                  <Button
                    size="small"
                    danger
                    disabled={!can('governance:decide')}
                    onClick={() => governanceApi.decide(row.id!, false).then(load)}
                  >
                    驳回
                  </Button>
                </Space>
              ),
            },
          ]}
        />
      )}
    </Space>
  )
}
