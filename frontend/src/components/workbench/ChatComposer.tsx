import { Alert, Button, Input, Space, Switch, Tooltip } from 'antd'
import { BRAND } from '../../brand'
import { SendOutlined, ThunderboltOutlined } from '@ant-design/icons'

const { TextArea } = Input

type Props = {
  value: string
  onChange: (v: string) => void
  onSend: () => void
  loading?: boolean
  composerLocked?: boolean
  statusHint?: string
  streamMode: boolean
  onStreamModeChange: (v: boolean) => void
  autoCreateWarehouse?: boolean
  onAutoCreateWarehouseChange?: (v: boolean) => void
  onSendStream?: () => void
}

export default function ChatComposer({
  value,
  onChange,
  onSend,
  loading,
  composerLocked = false,
  statusHint,
  streamMode,
  onStreamModeChange,
  autoCreateWarehouse = true,
  onAutoCreateWarehouseChange,
  onSendStream,
}: Props) {
  const locked = composerLocked || loading

  return (
    <div className="workbench-composer">
      {statusHint ? (
        <Alert type="info" showIcon message={statusHint} style={{ marginBottom: 8 }} />
      ) : null}
      <TextArea
        value={value}
        onChange={(e) => onChange(e.target.value)}
        placeholder={`向${BRAND.nameCn}提问：问数、ETL、Volume 摄取、语义治理…`}
        autoSize={{ minRows: 2, maxRows: 6 }}
        disabled={locked}
        onPressEnter={(e) => {
          if (!e.shiftKey) {
            e.preventDefault()
            if (locked) return
            if (streamMode) onSendStream?.()
            else onSend()
          }
        }}
      />
      <div className="workbench-composer-actions">
        <Space wrap>
          <Tooltip title="开启：分层不足时自动规划并触发清洗入仓（ETL）。关闭：轻量问数，优先直接出图，不自动建仓。">
            <Switch
              checkedChildren="自动入仓"
              unCheckedChildren="轻量"
              checked={autoCreateWarehouse}
              onChange={onAutoCreateWarehouseChange}
              disabled={!onAutoCreateWarehouseChange || locked}
            />
          </Tooltip>
          <Tooltip title="开启后使用 SSE 流式返回">
            <Switch
              checkedChildren="流式"
              unCheckedChildren="同步"
              checked={streamMode}
              onChange={onStreamModeChange}
              disabled={locked}
            />
          </Tooltip>
          <Button
            type="primary"
            icon={streamMode ? <ThunderboltOutlined /> : <SendOutlined />}
            loading={loading}
            onClick={() => (streamMode ? onSendStream?.() : onSend())}
            disabled={locked || !value.trim()}
          >
            {streamMode ? '流式发送' : '发送'}
          </Button>
        </Space>
        <span className="workbench-composer-hint">Enter 发送 · Shift+Enter 换行</span>
      </div>
    </div>
  )
}