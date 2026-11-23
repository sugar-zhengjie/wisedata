import { Tag } from 'antd'
import { AGENT_META } from './agentMeta'

export default function AgentTag({ agent }: { agent?: string }) {
  if (!agent) return null
  const meta = AGENT_META[agent] ?? { label: agent, color: 'default' as const }
  return (
    <Tag color={meta.color} style={{ marginRight: 0 }}>
      {meta.label}
    </Tag>
  )
}