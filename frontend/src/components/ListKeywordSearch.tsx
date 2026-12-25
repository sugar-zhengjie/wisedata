import { Input } from 'antd'

type Props = {
  value: string
  onChange: (value: string) => void
  placeholder?: string
  width?: number
}

export default function ListKeywordSearch({
  value,
  onChange,
  placeholder = '搜索编码、名称…',
  width = 280,
}: Props) {
  return (
    <Input.Search
      allowClear
      style={{ width }}
      placeholder={placeholder}
      value={value}
      onChange={(e) => onChange(e.target.value)}
      onSearch={(v) => onChange(v)}
    />
  )
}