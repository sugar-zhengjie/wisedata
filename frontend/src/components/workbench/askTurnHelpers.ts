import type { ConversationEvent } from '../../api/types'
import type { ChatTurn } from './types'

export function userQuestionBeforeTurn(turns: ChatTurn[], turnIndex: number): string | undefined {
  for (let i = turnIndex - 1; i >= 0; i--) {
    if (turns[i].role === 'user') {
      const text = turns[i].content?.trim()
      return text || undefined
    }
  }
  return undefined
}

/** 该条助手回复下方是否应显示「再检查 / 直接问数」 */
export function turnOffersAskActions(turn: ChatTurn): boolean {
  if (turn.role !== 'assistant' || turn.streaming) {
    return false
  }
  if (turn.events?.some((e) => e.type === 'chart_spec')) {
    return false
  }
  const types = new Set(turn.events?.map((e) => e.type) ?? [])
  if (
    types.has('ask_follow_up')
    || types.has('prerequisites_required')
    || types.has('clarification_required')
    || types.has('ask_confirmation_required')
    || types.has('ask_recheck_ok')
    || types.has('ask_workflow_error')
  ) {
    return true
  }
  const text = turn.content ?? ''
  return /直接问数|再检查问数/.test(text)
}

/** 事件卡片自己已经画出「再检查 / 直接问数」时，底部不要再补一排同样的按钮 */
export function eventOffersAskButtons(events?: ConversationEvent[]): boolean {
  if (!events?.length) {
    return false
  }
  return events.some((e) => {
    if (
      e.type === 'ask_follow_up'
      || e.type === 'prerequisites_required'
      || e.type === 'ask_confirmation_required'
      || e.type === 'ask_recheck_ok'
      || e.type === 'ask_workflow_error'
    ) {
      return true
    }
    return e.type === 'clarification_required' && e.payload?.reason !== 'prerequisites'
  })
}