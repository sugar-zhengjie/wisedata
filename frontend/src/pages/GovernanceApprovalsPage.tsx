import { Alert, Button, Drawer, Space, Table, Tag, Typography, message } from 'antd'
import type { ColumnsType } from 'antd/es/table'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { etlApi, governanceApi } from '../api'
import { useCapabilities } from '../hooks/useCapabilities'
import type { EtlFlow, GovApprovalReviewView } from '../api/types'
import { etlFlowCanSubmit, etlFlowStatusLabel, resolveEtlFlowOrigin } from '../api/types'
import { usePagedList } from '../hooks/usePagedList'
import DslReviewPanel from '../components/governance/DslReviewPanel'

function approvalStatusTag(status?: string) {
  if (status === 'PUBLISHED') return <Tag color="success">已通过</Tag>
  if (status === 'REJECTED') return <Tag color="error">已驳回</Tag>
  if (status === 'PENDING_APPROVAL') return <Tag color="processing">待审批</Tag>
  return <Tag>{status ?? '—'}</Tag>
}

function targetCell(row: GovApprovalReviewView) {
  const a = row.approval
  const id = a?.targetId
  if (a?.targetType === 'etl_flow' && id != null) {
    return (
      <Space direction="vertical" size={0}>
        <Link to={`/etl/flows/${id}`}>ETL 流程 #{id}</Link>
        {row.title ? <Typography.Text type="secondary">{row.title}</Typography.Text> : null}
      </Space>
    )
  }
  if (a?.targetType === 'sem_metric' && id != null) {
    return (
      <Space direction="vertical" size={0}>
        <Link to="/semantic/metrics">指标 #{id}</Link>
        {row.title ? <Typography.Text type="secondary">{row.title}</Typography.Text> : null}
      </Space>
    )
  }
  return id ?? '—'
}

function baseReviewColumns(): ColumnsType<GovApprovalReviewView> {
  return [
    {
      title: 'ID',
      width: 80,
      render: (_, row) => row.approval?.id,
    },
    {
      title: '类型',
      width: 120,
      render: (_, row) => row.approval?.targetType,
    },
    {
      title: '目标',
      render: (_, row) => targetCell(row),
    },
    {
      title: 'DSL',
      width: 100,
      render: (_, row) => (row.dslJson ? <Tag color="blue">可查</Tag> : <Tag>无</Tag>),
    },
    {
      title: '状态',
      width: 120,
      render: (_, row) => approvalStatusTag(row.approval?.status),
    },
  ]
}

export default function GovernanceApprovalsPage() {
  const {
    records: pendingReviews,
    loading: pendingLoading,
    pagination: pendingPagination,
    reload: reloadPending,
  } = usePagedList((page, size) => governanceApi.pageApprovalsReview({ page, size, status: 'pending' }))
  const {
    records: decidedReviews,
    loading: decidedLoading,
    pagination: decidedPagination,
    reload: reloadDecided,
  } = usePagedList((page, size) => governanceApi.pageApprovalsReview({ page, size, status: 'decided' }))
  const [dslDrawer, setDslDrawer] = useState<GovApprovalReviewView | null>(null)
  const {
    records: flowRecords,
    loading: draftsLoading,
    pagination: draftsPagination,
    reload: reloadDrafts,
  } = usePagedList((page, size) =>
    etlApi.pageFlows({ page, size, statuses: 'DRAFT,REJECTED' }),
  )
  const [submittingId, setSubmittingId] = useState<number | null>(null)
  const { can } = useCapabilities()

  const reload = () => {
    reloadPending()
    reloadDecided()
    reloadDrafts()
  }

  const submit = async (flowId: number) => {
    setSubmittingId(flowId)
    try {
      await etlApi.submitFlow(flowId)
      message.success(`流程 #${flowId} 已提交，可在下方待审批里通过`)
      reload()
    } catch (e) {
      message.error(e instanceof Error ? e.message : '提交审批失败')
    } finally {
      setSubmittingId(null)
    }
  }

  const expandableReview = {
    expandedRowRender: (row: GovApprovalReviewView) => <DslReviewPanel review={row} />,
    rowExpandable: (row: GovApprovalReviewView) => Boolean(row.dslJson || row.sqlPreview || row.compileNote),
  }

  const pendingColumns: ColumnsType<GovApprovalReviewView> = [
    ...baseReviewColumns(),
    {
      title: '提交人',
      width: 100,
      render: (_, row) => row.approval?.submittedBy ?? '—',
    },
    {
      title: '操作',
      width: 260,
      render: (_, row) => {
        const id = row.approval?.id
        if (id == null) return null
        return (
          <Space wrap>
            <Button size="small" onClick={() => setDslDrawer(row)}>
              查看 DSL
            </Button>
            <Button
              size="small"
              disabled={!can('governance:decide')}
              onClick={() => governanceApi.decide(id, true).then(reload)}
            >
              通过
            </Button>
            <Button
              size="small"
              danger
              disabled={!can('governance:decide')}
              onClick={() => governanceApi.decide(id, false).then(reload)}
            >
              驳回
            </Button>
          </Space>
        )
      },
    },
  ]

  const decidedColumns: ColumnsType<GovApprovalReviewView> = [
    ...baseReviewColumns(),
    {
      title: '审批人',
      width: 100,
      render: (_, row) => row.approval?.decidedBy ?? '—',
    },
    {
      title: '审批时间',
      width: 170,
      render: (_, row) => row.approval?.decidedAt ?? '—',
    },
    {
      title: '意见',
      ellipsis: true,
      render: (_, row) => row.approval?.comment ?? '—',
    },
    {
      title: '操作',
      width: 120,
      render: (_, row) => (
        <Button size="small" onClick={() => setDslDrawer(row)}>
          查看 DSL
        </Button>
      ),
    },
  ]

  const drawerPending = dslDrawer?.approval?.status === 'PENDING_APPROVAL'

  return (
    <Space direction="vertical" size={16} style={{ width: '100%' }}>
      <div>
        <Typography.Title level={4} style={{ marginBottom: 4 }}>
          治理审批
        </Typography.Title>
        <Typography.Text type="secondary">
          问数生成的 ETL 草案默认还是草稿，不会自动出现在待审批里。先提交，再点通过，然后回到画布做全量运行。
          审核时可展开或点击「查看 DSL」核对 AnalyticsQuery 与编译 SQL；已通过的记录在下方的「已审批」中可回看。
        </Typography.Text>
      </div>

      <Typography.Title level={5} style={{ margin: 0 }}>
        尚未提交
      </Typography.Title>
      {flowRecords.length === 0 && !draftsLoading ? (
        <Alert type="info" showIcon message="没有待提交的 ETL 草案" />
      ) : (
        <Table
          rowKey="id"
          loading={draftsLoading}
          dataSource={flowRecords}
          pagination={draftsPagination}
          columns={[
            { title: '流程', dataIndex: 'id', width: 90, render: (id) => `#${id}` },
            { title: '名称', dataIndex: 'name', ellipsis: true },
            {
              title: '来源',
              width: 110,
              render: (_, row: EtlFlow) =>
                resolveEtlFlowOrigin(row) === 'workflow_spawn' ? (
                  <Tag color="purple">问数衍生</Tag>
                ) : (
                  <Tag>数据清洗</Tag>
                ),
            },
            {
              title: '状态',
              dataIndex: 'status',
              width: 120,
              render: (s) => <Tag>{etlFlowStatusLabel(s)}</Tag>,
            },
            {
              title: '操作',
              width: 220,
              render: (_, row) => (
                <Space>
                  <Link to={`/etl/flows/${row.id}`}>打开画布</Link>
                  <Button
                    size="small"
                    type="primary"
                    disabled={!can('etl:submit') || row.id == null || !etlFlowCanSubmit(row.status)}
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
      {pendingReviews.length === 0 && !pendingLoading ? (
        <Alert type="info" showIcon message="还没有已提交的审批单。上面的草案提交后会出现在这里。" />
      ) : (
        <Table
          rowKey={(row) => String(row.approval?.id ?? row.title)}
          loading={pendingLoading}
          dataSource={pendingReviews}
          pagination={pendingPagination}
          expandable={expandableReview}
          columns={pendingColumns}
        />
      )}

      <Typography.Title level={5} style={{ margin: 0 }}>
        已审批
      </Typography.Title>
      {decidedReviews.length === 0 && !decidedLoading ? (
        <Alert type="info" showIcon message="暂无已审批记录（通过或驳回后会出现在这里）。" />
      ) : (
        <Table
          rowKey={(row) => `decided-${row.approval?.id ?? row.title}`}
          loading={decidedLoading}
          dataSource={decidedReviews}
          pagination={decidedPagination}
          expandable={expandableReview}
          columns={decidedColumns}
        />
      )}

      <Drawer
        title="审批 · 问数 DSL 与 SQL"
        width={640}
        open={dslDrawer != null}
        onClose={() => setDslDrawer(null)}
        extra={
          drawerPending && dslDrawer?.approval?.id != null ? (
            <Space>
              <Button
                type="primary"
                disabled={!can('governance:decide')}
                onClick={() =>
                  governanceApi.decide(dslDrawer.approval!.id!, true).then(() => {
                    setDslDrawer(null)
                    reload()
                  })
                }
              >
                通过
              </Button>
              <Button
                danger
                disabled={!can('governance:decide')}
                onClick={() =>
                  governanceApi.decide(dslDrawer.approval!.id!, false).then(() => {
                    setDslDrawer(null)
                    reload()
                  })
                }
              >
                驳回
              </Button>
            </Space>
          ) : null
        }
      >
        <DslReviewPanel review={dslDrawer} />
      </Drawer>
    </Space>
  )
}