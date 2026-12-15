import { Handle, Position, type NodeProps } from '@xyflow/react'
import { etlNodeMeta } from './etlNodeMeta'

export type EtlCanvasNodeData = {
  nodeName: string
  nodeType?: string
  targetLayer?: string
  nodeKey: string
}

export default function EtlFlowCanvasNode({ data, selected }: NodeProps) {
  const d = data as EtlCanvasNodeData
  const meta = etlNodeMeta(d.nodeType)
  const accent = meta.color
  return (
    <div
      style={{
        border: selected ? `2px solid ${accent}` : '1px solid #d9d9d9',
        borderRadius: 10,
        padding: '10px 14px',
        background: '#fff',
        minWidth: 160,
        boxShadow: selected ? '0 4px 12px rgba(0,0,0,0.08)' : '0 1px 4px rgba(0,0,0,0.06)',
      }}
    >
      <Handle type="target" position={Position.Top} style={{ background: accent }} />
      <div style={{ fontSize: 11, color: accent, fontWeight: 600, marginBottom: 4 }}>{meta.short}</div>
      <div style={{ fontWeight: 600, fontSize: 13, marginBottom: 4 }}>{d.nodeName}</div>
      {d.targetLayer ? (
        <div style={{ fontSize: 11, color: '#8c8c8c' }}>输出层 · {d.targetLayer}</div>
      ) : null}
      <div style={{ fontSize: 10, color: '#bfbfbf', marginTop: 4 }}>{d.nodeKey}</div>
      <Handle type="source" position={Position.Bottom} style={{ background: accent }} />
    </div>
  )
}

export const etlFlowNodeTypes = { etl: EtlFlowCanvasNode }