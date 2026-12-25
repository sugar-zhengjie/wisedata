import { Card, Divider, Space, Tag, Typography } from 'antd'
import { Link } from 'react-router-dom'
import { AGENT_META, ROUTE_HINTS } from './agentMeta'
import type { WorkbenchContext } from './types'
import WorkflowStepper from './WorkflowStepper'

type Props = {
  context: WorkbenchContext
  workflowRefreshToken?: number
  workflowUserTurn?: { userIndex: number; userCount: number } | null
  workflowFocusQuestion?: string
  workflowFocusUserTurnIndex?: number
  onWorkflowAssistantResponse?: (res: import('../../api/types').AgentResponse) => void
  pollingEnabled?: boolean
}

export default function WorkbenchContextPanel({
  context,
  workflowRefreshToken,
  workflowUserTurn,
  workflowFocusQuestion,
  workflowFocusUserTurnIndex,
  onWorkflowAssistantResponse,
  pollingEnabled = true,
}: Props) {
  const meta = context.lastAgent ? AGENT_META[context.lastAgent] : null

  return (
    <aside className="workbench-context">
      <div className="workbench-context-header">
        <Typography.Title level={5} style={{ margin: 0 }}>
          工作台（问数步骤）
        </Typography.Title>
      </div>
      <Typography.Text type="secondary" style={{ fontSize: 12 }}>
        Session · {context.sessionKey ? `${context.sessionKey.slice(0, 8)}…` : '—'}
      </Typography.Text>

      <Divider style={{ margin: '16px 0' }} />

      {context.sessionKey && workflowUserTurn ? (
        <WorkflowStepper
          sessionKey={context.sessionKey}
          refreshToken={workflowRefreshToken}
          workflowUserTurn={workflowUserTurn}
          focusQuestion={workflowFocusQuestion}
          focusUserTurnIndex={workflowFocusUserTurnIndex}
          onAssistantResponse={onWorkflowAssistantResponse}
          pollingEnabled={pollingEnabled}
        />
      ) : context.sessionKey ? (
        <Typography.Text type="secondary" style={{ fontSize: 12, display: 'block', lineHeight: 1.6 }}>
          点击左侧带「第 N 轮 · 助手回复」的<strong>执行回复</strong>气泡，此处显示该轮业务步骤；点用户问题或澄清说明不会展示流程。
        </Typography.Text>
      ) : null}

      <Divider style={{ margin: '16px 0' }} />

      <Card size="small" title="当前 Agent" bordered={false} className="workbench-context-card">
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
        <Card size="small" title="相关页面" bordered={false} className="workbench-context-card">
          <Link to={context.lastLink}>{ROUTE_HINTS[context.lastLink] ?? context.lastLink}</Link>
        </Card>
      ) : null}

      {context.lastJobs?.length ? (
        <Card size="small" title="关联作业" bordered={false} className="workbench-context-card">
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

      <Typography.Text strong>快捷入口</Typography.Text>
      <div className="workbench-quick-links">
        {Object.entries(ROUTE_HINTS).map(([path, label]) => (
          <Link key={path} to={path}>
            {label}
          </Link>
        ))}
      </div>
    </aside>
  )
}