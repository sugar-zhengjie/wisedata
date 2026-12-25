import { DeleteOutlined } from '@ant-design/icons'
import { Button, Popconfirm } from 'antd'

type Props = {
  count: number
  loading?: boolean
  disabled?: boolean
  label?: string
  title?: string
  description?: string
  onConfirm: () => void
}

export default function ListBatchDelete({
  count,
  loading,
  disabled,
  label = '批量删除',
  title = '批量删除所选？',
  description,
  onConfirm,
}: Props) {
  const blocked = disabled || count === 0
  return (
    <Popconfirm
      title={title}
      description={description ?? (count > 0 ? `将删除 ${count} 条记录，且不可恢复。` : undefined)}
      okText="删除"
      cancelText="取消"
      okButtonProps={{ danger: true }}
      disabled={blocked}
      onConfirm={onConfirm}
    >
      <Button danger disabled={blocked} loading={loading} icon={<DeleteOutlined />}>
        {label}
        {count > 0 ? ` (${count})` : ''}
      </Button>
    </Popconfirm>
  )
}