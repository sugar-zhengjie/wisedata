import type { ConversationEvent } from '../../api/types'
import type { ChatTurn } from './types'

function norm(s: string): string {
  return s.replace(/\s+/g, ' ').trim()
}

function eventDetailMessage(ev: ConversationEvent): string | undefined {
  const p = ev.payload ?? {}
  const raw = p.message ?? p.hint ?? p.userMessage
  return typeof raw === 'string' && raw.trim() ? raw.trim() : undefined
}

/** 正文与卡片重复时只保留卡片/操作区，避免同一澄清出现两遍 */
export function bubbleMainText(turn: ChatTurn): string {
  const text = (turn.content ?? '').trim()
  if (!text || turn.role !== 'assistant') {
    return turn.content ?? ''
  }
  const events = turn.events ?? []
  for (const ev of events) {
    if (
      ev.type === 'clarification_required'
      || ev.type === 'prerequisites_required'
      || ev.type === 'ask_confirmation_required'
      || ev.type === 'ask_recheck_ok'
      || ev.type === 'ask_workflow_error'
    ) {
      const detail = eventDetailMessage(ev)
      if (detail && norm(detail) === norm(text)) {
        return ''
      }
    }
  }
  if (events.some((e) => e.type === 'chart_spec') && text.length < 80) {
    return ''
  }
  return turn.content ?? ''
}

/** 合并重复澄清事件（后端偶发 prerequisites + clarification 同文） */
export function eventsForDisplay(events?: ConversationEvent[]): ConversationEvent[] | undefined {
  if (!events?.length) {
    return events
  }
  const draftSucceeded = events.some((e) => e.type === 'etl_draft_created')
  const out: ConversationEvent[] = []
  const seenMsg = new Set<string>()
  for (const ev of events) {
    if (draftSucceeded && ev.type === 'warehouse_etl_failed') {
      continue
    }
    if (ev.type === 'clarification_required' && ev.payload?.reason === 'prerequisites') {
      const dup = events.some(
        (e) => e.type === 'prerequisites_required' && eventDetailMessage(e) === eventDetailMessage(ev),
      )
      if (dup) {
        continue
      }
    }
    const msg = eventDetailMessage(ev)
    if (
      msg
      && (ev.type === 'clarification_required' || ev.type === 'prerequisites_required')
    ) {
      const key = `${ev.type}:${norm(msg)}`
      if (seenMsg.has(key)) {
        continue
      }
      seenMsg.add(key)
    }
    out.push(ev)
  }
  return out
}