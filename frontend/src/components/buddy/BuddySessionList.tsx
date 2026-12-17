import { Button, Typography } from 'antd'
import { PlusOutlined } from '@ant-design/icons'
import type { ConversationSessionItem } from '../../api/types'

type Props = {
  sessions: ConversationSessionItem[]
  activeKey: string | null
  onSelect: (sessionKey: string) => void
  onNew: () => void
}

function formatWhen(iso?: string) {
  if (!iso) return ''
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return ''
  return d.toLocaleString('zh-CN', {
    month: 'numeric',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  })
}

export default function BuddySessionList({ sessions, activeKey, onSelect, onNew }: Props) {
  return (
    <aside className="buddy-sessions">
      <div className="buddy-sessions-header">
        <Typography.Text strong>会话</Typography.Text>
        <Button size="small" type="primary" icon={<PlusOutlined />} onClick={onNew}>
          新会话
        </Button>
      </div>
      <div className="buddy-sessions-list">
        {sessions.length === 0 ? (
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            还没有历史会话。发送问题后会记在这里，切换页面再回来仍可打开。
          </Typography.Text>
        ) : (
          sessions.map((s) => (
            <button
              key={s.sessionKey}
              type="button"
              className={
                s.sessionKey === activeKey ? 'buddy-session-item buddy-session-item--active' : 'buddy-session-item'
              }
              onClick={() => onSelect(s.sessionKey)}
            >
              <span className="buddy-session-title">{s.title || '问数会话'}</span>
              <span className="buddy-session-time">{formatWhen(s.updatedAt)}</span>
            </button>
          ))
        )}
      </div>
    </aside>
  )
}
