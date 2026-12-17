import { Alert, Space, Tag, Typography } from 'antd'
import { Link } from 'react-router-dom'
import type { NodePreview, PreviewResult } from '../api/types'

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
  const failed = preview.chain?.find((n) => n.status === 'FAILED')
  const showJobAlert =
    preview.jobStatus === 'FAILED' || preview.jobStatus === 'CANCELLED' || failed != null

  return (
    <Space direction="vertical" size={12} style={{ width: '100%', marginBottom: 16 }}>
      <Space wrap size={8}>
        {preview.jobRunId ? (
          <Typography.Text type="secondary">最近作业 #{preview.jobRunId}</Typography.Text>
        ) : (
          <Typography.Text type="secondary">暂无运行记录</Typography.Text>
        )}
        {preview.jobStatus ? (
          <Tag color={statusColor[preview.jobStatus] || 'default'}>{preview.jobStatus}</Tag>
        ) : null}
        {preview.cached ? <Tag color="blue">数仓直读</Tag> : null}
        <Link to="/etl/jobs">在作业列表查看详情</Link>
      </Space>

      {showJobAlert && (preview.jobErrorMsg || failed?.errorLog) ? (
        <Alert
          type="error"
          showIcon
          message={preview.jobErrorMsg || `节点 ${failed?.nodeKey} 执行失败`}
          description={
            failed?.errorLog ? (
              <pre style={{ margin: 0, maxHeight: 160, overflow: 'auto', whiteSpace: 'pre-wrap' }}>
                {failed.errorLog}
              </pre>
            ) : undefined
          }
        />
      ) : null}

      <Typography.Text strong>执行链路</Typography.Text>
      {preview.chain?.map((node) => (
        <NodeStep
          key={node.nodeKey}
          node={node}
          active={highlightNodeKey === node.nodeKey || (failed?.nodeKey === node.nodeKey && !highlightNodeKey)}
        />
      ))}
    </Space>
  )
}

function NodeStep({ node, active }: { node: NodePreview; active?: boolean }) {
  const border =
    node.status === 'FAILED' ? '1px solid #ffccc7' : active ? '1px solid #91caff' : '1px solid #f0f0f0'
  return (
    <div style={{ padding: 10, borderRadius: 8, border, background: node.status === 'FAILED' ? '#fff2f0' : '#fafafa' }}>
      <Space wrap>
        <Typography.Text strong>
          {node.nodeName?.trim() || node.nodeKey}
        </Typography.Text>
        <Typography.Text type="secondary" style={{ fontSize: 12 }}>
          {node.nodeKey}
        </Typography.Text>
        {node.status ? <Tag color={statusColor[node.status] || 'default'}>{node.status}</Tag> : null}
        {node.rowCount != null ? (
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            行数 {node.rowCount}
          </Typography.Text>
        ) : null}
      </Space>
      {node.runLog ? (
        <Typography.Paragraph type="secondary" style={{ margin: '6px 0 0', fontSize: 12, marginBottom: 0 }}>
          {node.runLog}
        </Typography.Paragraph>
      ) : null}
      {node.status === 'FAILED' && node.errorLog && !active ? (
        <Typography.Paragraph type="danger" style={{ margin: '6px 0 0', fontSize: 12, marginBottom: 0 }}>
          {node.errorLog.split('\n')[0]}
        </Typography.Paragraph>
      ) : null}
    </div>
  )
}