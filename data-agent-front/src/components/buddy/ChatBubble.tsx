import { Avatar, Typography } from 'antd'
import { UserOutlined, RobotOutlined } from '@ant-design/icons'
import AgentTag from './AgentTag'
import { RenderConversationEvents } from './EventCards'
import type { ChatTurn } from './types'
import './buddy.css'

export default function ChatBubble({ turn }: { turn: ChatTurn }) {
  const isUser = turn.role === 'user'
  return (
    <div className={`buddy-bubble-row ${isUser ? 'buddy-bubble-row--user' : ''}`}>
      <Avatar
        className="buddy-bubble-avatar"
        icon={isUser ? <UserOutlined /> : <RobotOutlined />}
        style={{
          background: isUser ? '#1677ff' : '#f0f0f0',
          color: isUser ? '#fff' : '#595959',
        }}
      />
      <div className={`buddy-bubble ${isUser ? 'buddy-bubble--user' : 'buddy-bubble--assistant'}`}>
        {!isUser && (
          <div className="buddy-bubble-meta">
            <AgentTag agent={turn.agentUsed} />
            {turn.streaming ? (
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                生成中…
              </Typography.Text>
            ) : null}
          </div>
        )}
        <Typography.Paragraph style={{ marginBottom: 0, whiteSpace: 'pre-wrap' }}>
          {turn.content || ' '}
        </Typography.Paragraph>
        {!isUser ? (
          <RenderConversationEvents events={turn.events} jobRefs={turn.platformJobRefs} />
        ) : null}
      </div>
    </div>
  )
}