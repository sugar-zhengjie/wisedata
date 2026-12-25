import { Alert, Collapse, Space, Tag, Typography } from 'antd'
import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'
import type { NodePreview, PreviewResult, QueryResult } from '../api/types'
import EtlRunLogView from './etl/EtlRunLogView'
import QueryPreviewTable from './QueryPreviewTable'

const statusColor: Record<string, string> = {
  SUCCESS: 'green',
  REUSED: 'cyan',
  NO_DATA: 'default',
  RUNNING: 'blue',
  FAILED: 'red',
  SKIPPED: 'default',
  CANCELLED: 'orange',
  PENDING: 'default',
}

type Props = {
  preview: PreviewResult
  highlightNodeKey?: string
}

export default function EtlPreviewRunChain({ preview, highlightNodeKey }: Props) {
  const chain = preview.chain ?? []
  const failed = chain.find((n) => n.status === 'FAILED')
  const showJobAlert =
    preview.jobStatus === 'FAILED' || preview.jobStatus === 'CANCELLED' || failed != null

  return (
    <Space direction="vertical" size={16} style={{ width: '100%' }}>
      <Space wrap size={8}>
        {preview.jobRunId ? (
          <Typography.Text type="secondary">预览作业 #{preview.jobRunId}</Typography.Text>
        ) : (
          <Typography.Text type="secondary">暂无运行记录</Typography.Text>
        )}
        {preview.jobStatus ? (
          <Tag color={statusColor[preview.jobStatus] || 'default'}>{preview.jobStatus}</Tag>
        ) : null}
        {preview.cached ? <Tag color="blue">数仓直读</Tag> : null}
        <Link to="/etl/jobs">作业列表</Link>
      </Space>

      {showJobAlert && (preview.jobErrorMsg || failed?.errorLog) ? (
        <Alert
          type="error"
          showIcon
          message={preview.jobErrorMsg || `节点 ${failed?.nodeKey} 执行失败`}
          description={
            failed?.errorLog ? (
              <pre style={{ margin: 0, maxHeight: 120, overflow: 'auto', whiteSpace: 'pre-wrap', fontSize: 12 }}>
                {failed.errorLog}
              </pre>
            ) : undefined
          }
        />
      ) : null}

      {chain.length === 0 ? (
        <Typography.Text type="secondary">无节点链路数据</Typography.Text>
      ) : (
        <p
          style={{
            display: 'flex',
            flexDirection: 'column',
            gap: 0,
            margin: 0,
          }}
        >
          {chain.map((node, index) => {
            const active =
              highlightNodeKey === node.nodeKey ||
              (failed?.nodeKey === node.nodeKey && !highlightNodeKey)
            return (
              <span key={node.nodeKey} style={{ display: 'flex', flexDirection: 'column', alignItems: 'stretch' }}>
                <PipelineStep stepIndex={index + 1} node={node} active={active} isLast={index === chain.length - 1} />
                {index < chain.length - 1 ? <StepConnector /> : null}
              </span>
            )
          })}
        </p>
      )}
    </Space>
  )
}

function StepConnector() {
  return (
    <span
      style={{
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        height: 20,
        marginLeft: 15,
      }}
      aria-hidden
    >
      <span
        style={{
          width: 2,
          flex: 1,
          background: 'linear-gradient(180deg, #91caff 0%, #d9d9d9 100%)',
          borderRadius: 1,
        }}
      />
    </span>
  )
}

function PipelineStep({
  stepIndex,
  node,
  active,
  isLast: _isLast,
}: {
  stepIndex: number
  node: NodePreview
  active?: boolean
  isLast?: boolean
}) {
  const failed = node.status === 'FAILED'
  const ring = failed ? '#ff4d4f' : active ? '#1677ff' : '#d9d9d9'
  const bg = failed ? '#fff2f0' : active ? '#f0f7ff' : '#fafafa'

  const collapseItems: { key: string; label: string; children: ReactNode }[] = []
  if (node.runLog) {
    collapseItems.push({
      key: 'log',
      label: '执行报告',
      children: <EtlRunLogView text={node.runLog} />,
    })
  }
  if (node.sample?.length) {
    collapseItems.push({
      key: 'sample',
      label: '样本数据',
      children: <QueryPreviewTable data={nodeToQueryResult(node)} maxRows={5} />,
    })
  }
  if (node.errorLog) {
    collapseItems.unshift({
      key: 'err',
      label: '错误日志',
      children: (
        <pre
          style={{
            margin: 0,
            fontSize: 11,
            maxHeight: 100,
            overflow: 'auto',
            color: '#cf1322',
            whiteSpace: 'pre-wrap',
          }}
        >
          {node.errorLog}
        </pre>
      ),
    })
  }

  return (
    <span
      style={{
        display: 'flex',
        gap: 12,
        padding: '10px 12px',
        borderRadius: 10,
        border: `1px solid ${failed ? '#ffccc7' : active ? '#91caff' : '#f0f0f0'}`,
        background: bg,
      }}
    >
      <span
        style={{
          flexShrink: 0,
          width: 32,
          height: 32,
          borderRadius: '50%',
          border: `2px solid ${ring}`,
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          fontWeight: 600,
          fontSize: 13,
          color: failed ? '#cf1322' : active ? '#1677ff' : '#595959',
          background: '#fff',
        }}
      >
        {stepIndex}
      </span>
      <span style={{ flex: 1, minWidth: 0 }}>
        <Space wrap size={4} style={{ marginBottom: 4 }}>
          <Typography.Text strong style={{ fontSize: 13 }}>
            {node.nodeName?.trim() || node.nodeKey}
          </Typography.Text>
          {node.status ? (
            <Tag color={statusColor[node.status] || 'default'} style={{ margin: 0 }}>
              {node.status}
            </Tag>
          ) : null}
          {node.rowCount != null ? (
            <Typography.Text type="secondary" style={{ fontSize: 12 }}>
              {node.rowCount} 行
            </Typography.Text>
          ) : null}
        </Space>
        <Typography.Text type="secondary" style={{ fontSize: 11, display: 'block' }}>
          {node.nodeKey}
        </Typography.Text>
        {collapseItems.length > 0 ? (
          <Collapse
            ghost
            size="small"
            style={{ marginTop: 6 }}
            defaultActiveKey={node.runLog && node.runLog.length > 80 ? ['log'] : []}
            items={collapseItems}
          />
        ) : null}
      </span>
    </span>
  )
}

function nodeToQueryResult(node: NodePreview): QueryResult {
  return {
    columns: node.columns ?? [],
    rows: node.sample ?? [],
  }
}