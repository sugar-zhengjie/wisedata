import { Button, Popconfirm, Typography } from 'antd'
import { DeleteOutlined, PlusOutlined } from '@ant-design/icons'
import type { ConversationSessionItem } from '../../api/types'
import { formatDateTime } from '../../utils/formatDateTime'

type Props = {
  sessions: ConversationSessionItem[]
  activeKey: string | null
  onSelect: (sessionKey: string) => void
  onNew: () => void
  onDelete: (sessionKey: string) => void
}

export default function WorkbenchSessionList({ sessions, activeKey, onSelect, onNew, onDelete }: Props) {
  return (
    <aside className="workbench-sessions">
      <div className="workbench-sessions-header">
        <Typography.Text strong>会话</Typography.Text>
        <Button size="small" type="primary" icon={<PlusOutlined />} onClick={onNew}>
          新会话
        </Button>
      </div>
      <div className="workbench-sessions-list">
        {sessions.length === 0 ? (
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            还没有历史会话。发送问题后会记在这里，切换页面再回来仍可打开。
          </Typography.Text>
        ) : (
          sessions.map((s) => (
            <div
              key={s.sessionKey}
              className={
                s.sessionKey === activeKey
                  ? 'workbench-session-row workbench-session-row--active'
                  : 'workbench-session-row'
              }
            >
              <button type="button" className="workbench-session-item" onClick={() => onSelect(s.sessionKey)}>
                <span className="workbench-session-title">{s.title || '问数会话'}</span>
                <span className="workbench-session-time" title={`创建 ${formatDateTime(s.createdAt)}`}>
                  {s.createdAt ? `创建 ${formatDateTime(s.createdAt)}` : formatDateTime(s.updatedAt)}
                </span>
              </button>
              <Popconfirm
                title="删除此会话？"
                description="聊天记录不可恢复，可从「新会话」重新开始。"
                okText="删除"
                cancelText="取消"
                okButtonProps={{ danger: true }}
                onConfirm={() => onDelete(s.sessionKey)}
              >
                <Button
                  type="text"
                  size="small"
                  danger
                  className="workbench-session-delete"
                  icon={<DeleteOutlined />}
                  aria-label="删除会话"
                  onClick={(e) => e.stopPropagation()}
                />
              </Popconfirm>
            </div>
          ))
        )}
      </div>
    </aside>
  )
}
