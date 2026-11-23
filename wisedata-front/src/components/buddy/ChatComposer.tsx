import { Button, Input, Space, Switch, Tooltip } from 'antd'
import { BRAND } from '../../brand'
import { SendOutlined, ThunderboltOutlined } from '@ant-design/icons'

const { TextArea } = Input

type Props = {
  value: string
  onChange: (v: string) => void
  onSend: () => void
  loading?: boolean
  streamMode: boolean
  onStreamModeChange: (v: boolean) => void
  onSendStream?: () => void
}

export default function ChatComposer({
  value,
  onChange,
  onSend,
  loading,
  streamMode,
  onStreamModeChange,
  onSendStream,
}: Props) {
  return (
    <div className="buddy-composer">
      <TextArea
        value={value}
        onChange={(e) => onChange(e.target.value)}
        placeholder={`向${BRAND.nameCn}提问：问数、ETL、Volume 摄取、语义治理…`}
        autoSize={{ minRows: 2, maxRows: 6 }}
        onPressEnter={(e) => {
          if (!e.shiftKey) {
            e.preventDefault()
            if (streamMode) onSendStream?.()
            else onSend()
          }
        }}
      />
      <div className="buddy-composer-actions">
        <Space>
          <Tooltip title="开启后使用 SSE 流式返回">
            <Switch
              checkedChildren="流式"
              unCheckedChildren="同步"
              checked={streamMode}
              onChange={onStreamModeChange}
            />
          </Tooltip>
          <Button
            type="primary"
            icon={streamMode ? <ThunderboltOutlined /> : <SendOutlined />}
            loading={loading}
            onClick={() => (streamMode ? onSendStream?.() : onSend())}
            disabled={!value.trim()}
          >
            {streamMode ? '流式发送' : '发送'}
          </Button>
        </Space>
        <span className="buddy-composer-hint">Enter 发送 · Shift+Enter 换行</span>
      </div>
    </div>
  )
}