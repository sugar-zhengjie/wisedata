import { Card, Divider, Space, Tag, Typography } from 'antd'
import { Link } from 'react-router-dom'
import { AGENT_META, ROUTE_HINTS } from './agentMeta'
import type { BuddyContext } from './types'
import WorkflowStepper from './WorkflowStepper'

type Props = {
  context: BuddyContext
  workflowRefreshToken?: number
}

export default function BuddyContextPanel({ context, workflowRefreshToken }: Props) {
  const meta = context.lastAgent ? AGENT_META[context.lastAgent] : null

  return (
    <aside className="buddy-context">
      <div className="buddy-context-header">
        <Typography.Title level={5} style={{ margin: 0 }}>
          工作台
        </Typography.Title>
      </div>
      <Typography.Text type="secondary" style={{ fontSize: 12 }}>
        Session · {context.sessionKey ? `${context.sessionKey.slice(0, 8)}…` : '—'}
      </Typography.Text>

      <Divider style={{ margin: '16px 0' }} />

      <Card size="small" title="当前 Agent" bordered={false} className="buddy-context-card">
        {meta ? (
          <Space direction="vertical" size={4}>
            <Tag color={meta.color}>{meta.label}</Tag>
            <Typography.Text type="secondary">{meta.desc}</Typography.Text>
          </Space>
        ) : (
          <Typography.Text type="secondary">发送消息后显示路由到的专家 Agent</Typography.Text>
        )}
      </Card>

      {context.lastLink ? (
        <Card size="small" title="相关页面" bordered={false} className="buddy-context-card">
          <Link to={context.lastLink}>{ROUTE_HINTS[context.lastLink] ?? context.lastLink}</Link>
        </Card>
      ) : null}

      {context.lastJobs?.length ? (
        <Card size="small" title="关联作业" bordered={false} className="buddy-context-card">
          {context.lastJobs.map((j) => (
            <div key={j.platformJobId}>
              <Typography.Text>
                {j.jobType} · {j.status}
              </Typography.Text>
            </div>
          ))}
          <Link to="/platform/jobs">平台作业</Link>
        </Card>
      ) : null}

      {context.sessionKey ? (
        <WorkflowStepper sessionKey={context.sessionKey} refreshToken={workflowRefreshToken} />
      ) : null}

      <Divider style={{ margin: '16px 0' }} />

      <Typography.Text strong>快捷入口</Typography.Text>
      <div className="buddy-quick-links">
        {Object.entries(ROUTE_HINTS).map(([path, label]) => (
          <Link key={path} to={path}>
            {label}
          </Link>
        ))}
      </div>
    </aside>
  )
}