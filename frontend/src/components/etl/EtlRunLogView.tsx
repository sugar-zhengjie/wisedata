import { Alert, Table, Typography } from 'antd'
import type { ReactNode } from 'react'

type Section = { title: string; body: string }

type Block =
  | { type: 'paragraph'; lines: string[] }
  | { type: 'ul'; items: string[] }
  | { type: 'ol'; items: string[] }
  | { type: 'table'; headers: string[]; rows: string[][] }

/** 将 Agent 输出的 Markdown 风格 runLog 拆成可扫读的区块 */
export default function EtlRunLogView({ text }: { text: string }) {
  const normalized = text.replace(/\r\n/g, '\n').trim()
  if (!normalized) {
    return null
  }

  const sections = splitSections(normalized)
  const lead = sections.length > 0 && sections[0].title === '' ? sections.shift() : null
  const titled = sections.filter((s) => s.title)

  return (
    <div style={{ fontSize: 12, lineHeight: 1.55 }}>
      {lead ? (
        <Alert
          type="success"
          showIcon
          style={{ marginBottom: 10, padding: '8px 12px' }}
          message={firstLine(lead.body)}
          description={leadBodyRest(lead.body) ? <BodyBlocks text={leadBodyRest(lead.body)} /> : undefined}
        />
      ) : null}

      {titled.map((sec) => (
        <div
          key={sec.title}
          style={{
            marginBottom: 12,
            padding: '10px 12px',
            borderRadius: 8,
            border: '1px solid #f0f0f0',
            background: '#fafafa',
          }}
        >
          <Typography.Text strong style={{ fontSize: 13, display: 'block', marginBottom: 8 }}>
            {sec.title}
          </Typography.Text>
          <BodyBlocks text={sec.body} />
        </div>
      ))}

      {titled.length === 0 && !lead ? <BodyBlocks text={normalized} /> : null}
    </div>
  )
}

function splitSections(text: string): Section[] {
  const parts = text.split(/\n(?=##\s+)/)
  return parts.map((chunk) => {
    const trimmed = chunk.trim()
    const m = /^##\s+(.+?)(?:\n|$)([\s\S]*)$/m.exec(trimmed)
    if (m) {
      return { title: m[1].trim(), body: m[2].trim() }
    }
    return { title: '', body: trimmed }
  })
}

function firstLine(body: string): string {
  const line = body.split('\n').find((l) => l.trim())
  return line?.trim() ?? body.slice(0, 120)
}

function leadBodyRest(body: string): string {
  const lines = body.split('\n')
  const first = lines.findIndex((l) => l.trim())
  if (first < 0) return ''
  return lines
    .slice(first + 1)
    .join('\n')
    .trim()
}

function BodyBlocks({ text }: { text: string }) {
  const blocks = parseBlocks(text)
  return (
    <>
      {blocks.map((b, i) => (
        <BlockView key={i} block={b} />
      ))}
    </>
  )
}

function parseBlocks(text: string): Block[] {
  const lines = text.split('\n')
  const blocks: Block[] = []
  let i = 0

  while (i < lines.length) {
    const line = lines[i]
    if (!line.trim()) {
      i++
      continue
    }
    if (isTableRow(line) && i + 1 < lines.length && isTableSeparator(lines[i + 1])) {
      const headers = parseTableRow(line)
      i += 2
      const rows: string[][] = []
      while (i < lines.length && isTableRow(lines[i])) {
        rows.push(parseTableRow(lines[i]))
        i++
      }
      blocks.push({ type: 'table', headers, rows })
      continue
    }
    if (/^[-*]\s+/.test(line.trim()) || /^✅/.test(line.trim()) || /^⚠️/.test(line.trim())) {
      const items: string[] = []
      while (i < lines.length) {
        const t = lines[i].trim()
        if (!t) break
        if (/^[-*]\s+/.test(t) || /^✅/.test(t) || /^⚠️/.test(t) || /^\d+\.\s+/.test(t)) {
          items.push(stripListMarker(t))
          i++
        } else break
      }
      blocks.push({ type: 'ul', items })
      continue
    }
    if (/^\d+\.\s+/.test(line.trim())) {
      const items: string[] = []
      while (i < lines.length && /^\d+\.\s+/.test(lines[i].trim())) {
        items.push(stripListMarker(lines[i].trim()))
        i++
      }
      blocks.push({ type: 'ol', items })
      continue
    }
    const para: string[] = []
    while (i < lines.length && lines[i].trim() && !isTableRow(lines[i]) && !/^##\s+/.test(lines[i])) {
      if (/^[-*]\s+/.test(lines[i].trim()) || /^\d+\.\s+/.test(lines[i].trim())) break
      para.push(lines[i])
      i++
    }
    if (para.length) {
      blocks.push({ type: 'paragraph', lines: para })
    }
  }
  return blocks
}

function BlockView({ block }: { block: Block }) {
  switch (block.type) {
    case 'table':
      return (
        <Table
          size="small"
          pagination={false}
          scroll={{ x: 'max-content' }}
          style={{ marginBottom: 8 }}
          columns={block.headers.map((h, ci) => ({
            title: formatInline(h),
            dataIndex: String(ci),
            key: String(ci),
            ellipsis: true,
            render: (v: string) => formatInline(v ?? ''),
          }))}
          dataSource={block.rows.map((row, ri) => {
            const rec: Record<string, string> = { key: String(ri) }
            row.forEach((cell, ci) => {
              rec[String(ci)] = cell
            })
            return rec
          })}
          rowKey="key"
        />
      )
    case 'ul':
      return (
        <ul style={{ margin: '0 0 8px', paddingLeft: 18 }}>
          {block.items.map((item, idx) => (
            <li key={idx} style={{ marginBottom: 4 }}>
              {formatInline(item)}
            </li>
          ))}
        </ul>
      )
    case 'ol':
      return (
        <ol style={{ margin: '0 0 8px', paddingLeft: 18 }}>
          {block.items.map((item, idx) => (
            <li key={idx} style={{ marginBottom: 4 }}>
              {formatInline(item)}
            </li>
          ))}
        </ol>
      )
    case 'paragraph':
      return (
        <Typography.Paragraph style={{ marginBottom: 8, whiteSpace: 'pre-wrap' }}>
          {block.lines.map((l, idx) => (
            <span key={idx}>
              {idx > 0 ? <br /> : null}
              {formatInline(l)}
            </span>
          ))}
        </Typography.Paragraph>
      )
    default:
      return null
  }
}

function formatInline(line: string): ReactNode {
  const parts = line.split(/(\*\*[^*]+\*\*|`[^`]+`)/g)
  return parts.map((part, i) => {
    if (part.startsWith('**') && part.endsWith('**')) {
      return <strong key={i}>{part.slice(2, -2)}</strong>
    }
    if (part.startsWith('`') && part.endsWith('`')) {
      return (
        <Typography.Text code key={i} style={{ fontSize: 11 }}>
          {part.slice(1, -1)}
        </Typography.Text>
      )
    }
    return <span key={i}>{part}</span>
  })
}

function isTableRow(line: string): boolean {
  const t = line.trim()
  return t.startsWith('|') && t.endsWith('|') && t.includes('|')
}

function isTableSeparator(line: string): boolean {
  return /^\|[\s\-:|]+\|$/.test(line.trim())
}

function parseTableRow(line: string): string[] {
  return line
    .trim()
    .slice(1, -1)
    .split('|')
    .map((c) => c.trim())
}

function stripListMarker(line: string): string {
  return line
    .replace(/^[-*]\s+/, '')
    .replace(/^\d+\.\s+/, '')
    .trim()
}