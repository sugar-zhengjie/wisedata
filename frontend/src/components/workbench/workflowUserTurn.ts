import type { ChatTurn } from './types'
import type { ConversationEvent } from '../../api/types'

/** 会话内第几轮问数（从 1 起），用于气泡与右侧步骤同一套编号 */
export function conversationRoundForTurn(turns: ChatTurn[], turnIndex: number): number | null {
  const turn = turns[turnIndex]
  if (!turn) {
    return null
  }
  if (turn.role === 'user') {
    let n = 0
    for (let i = 0; i <= turnIndex; i++) {
      if (turns[i].role === 'user') {
        n++
      }
    }
    return n
  }
  const bound = workflowBoundIndex(turn.events)
  if (bound != null) {
    return bound + 1
  }
  for (let i = turnIndex - 1; i >= 0; i--) {
    if (turns[i].role === 'user') {
      let n = 0
      for (let j = 0; j <= i; j++) {
        if (turns[j].role === 'user') {
          n++
        }
      }
      return n
    }
  }
  return null
}

export function roundLabelForUserMessage(round: number): string {
  return `第 ${round} 轮 · 你的问题`
}

export function roundLabelForAssistantReply(round: number, events?: ConversationEvent[]): string {
  const runId = workflowBoundRunId(events)
  const runPart = runId ? ` · 流程 ${runId.slice(-6)}` : ''
  return `第 ${round} 轮 · 助手回复${runPart}`
}

export function roundLabelForWorkflowSteps(round: number, totalRounds: number, archived?: boolean): string {
  const base = `第 ${round} 轮 · 业务步骤`
  if (archived) {
    return `${base}（历史，共 ${totalRounds} 轮）`
  }
  return `${base}（当前选中 · 会话共 ${totalRounds} 轮问数）`
}

/** 是否为主执行类助手气泡（点它才展示右侧业务步骤；用户问题 / 纯澄清不算） */
export function assistantTurnShowsWorkflowPanel(t: ChatTurn): boolean {
  if (t.role !== 'assistant' || t.streaming) {
    return false
  }
  const ev = t.events ?? []
  if (
    ev.some(
      (e) =>
        e.type === 'bi_chart'
        || e.type === 'analytics_chart'
        || e.type === 'chart_spec'
        || e.type === 'ask_trust'
        || e.type === 'nl2sql_result'
        || e.type === 'analytics_resumed',
    )
  ) {
    return true
  }
  if (
    ev.some(
      (e) =>
        e.type === 'flow_run_progress' || e.type === 'flow_submitted' || e.type === 'flow_draft_ready',
    )
  ) {
    return true
  }
  if (workflowBoundIndex(ev) != null && !assistantIsClarifyContinuation(t)) {
    return true
  }
  if (t.agentUsed === 'ETL' && !assistantIsEtlSidecar(t)) {
    return true
  }
  if (t.agentUsed === 'ANALYTICS' && !assistantIsClarifyContinuation(t)) {
    return true
  }
  return false
}

export function lastWorkflowAssistantTurnId(turns: ChatTurn[]): string | undefined {
  for (let i = turns.length - 1; i >= 0; i--) {
    if (assistantTurnShowsWorkflowPanel(turns[i])) {
      return turns[i].id
    }
  }
  return undefined
}

/** 会话内问数 workflow 锚定用户下标，与后端 workflowRunHistory / liveUserTurnIndex 对齐 */
export function workflowUserTurnForSelection(
  turns: ChatTurn[],
  selectedTurnId: string | null,
): { userIndex: number; userCount: number } | undefined {
  const userTurns = turns.filter((t) => t.role === 'user')
  const userCount = userTurns.length
  if (userCount === 0 || !selectedTurnId) {
    return undefined
  }
  const idx = turns.findIndex((t) => t.id === selectedTurnId)
  if (idx < 0) {
    return undefined
  }
  const selected = turns[idx]
  if (!assistantTurnShowsWorkflowPanel(selected)) {
    return undefined
  }
  let userTurnId = selected.id
  for (let i = idx - 1; i >= 0; i--) {
    if (turns[i].role === 'user') {
      userTurnId = turns[i].id
      break
    }
  }
  const anchorOrdinal = resolveWorkflowAnchorOrdinal(turns, userTurnId, userTurns)
  return { userIndex: anchorOrdinal, userCount }
}

function resolveWorkflowAnchorOrdinal(
  turns: ChatTurn[],
  userTurnId: string,
  userTurns: ChatTurn[],
): number {
  const userOrdinal = userTurns.findIndex((t) => t.id === userTurnId)
  if (userOrdinal <= 0) {
    return userOrdinal < 0 ? Math.max(0, userTurns.length - 1) : userOrdinal
  }
  const idx = turns.findIndex((t) => t.id === userTurnId)
  if (idx < 0) {
    return userOrdinal
  }
  let prevUserPos = -1
  for (let i = idx - 1; i >= 0; i--) {
    if (turns[i].role === 'user') {
      prevUserPos = i
      break
    }
  }
  if (prevUserPos < 0) {
    return userOrdinal
  }
  const between = turns.slice(prevUserPos + 1, idx)
  if (between.length > 0 && between.every((t) => assistantIsClarifyContinuation(t) || assistantIsEtlSidecar(t))) {
    return userTurns.findIndex((t) => t.id === turns[prevUserPos].id)
  }
  return userOrdinal
}

function assistantIsEtlSidecar(t: ChatTurn): boolean {
  if (t.role !== 'assistant' || t.agentUsed !== 'ETL') {
    return false
  }
  const ev = t.events ?? []
  return ev.some((e) => e.type === 'flow_submitted' || e.type === 'flow_draft_ready')
}

function assistantIsClarifyContinuation(t: ChatTurn): boolean {
  if (t.role !== 'assistant') {
    return false
  }
  const ev = t.events ?? []
  if (
    ev.some(
      (e) =>
        e.type === 'bi_chart'
        || e.type === 'analytics_chart'
        || e.type === 'chart_spec'
        || e.type === 'ask_trust'
        || e.type === 'nl2sql_result',
    )
  ) {
    return false
  }
  if (
    ev.some(
      (e) =>
        e.type === 'clarification_required'
        || e.type === 'prerequisites_required'
        || e.type === 'data_quality_low_confidence'
        || e.type === 'ask_confirmation_required'
        || e.type === 'build_confirmation_required'
    )
  ) {
    return true
  }
  return t.agentUsed === 'ANALYTICS' && !ev.some((e) => e.type === 'analytics_resumed')
}

export function workflowBoundIndex(events?: ConversationEvent[]): number | null {
  if (!events) {
    return null
  }
  for (const e of events) {
    if (e.type === 'workflow_bound' && e.payload && typeof e.payload === 'object') {
      const raw = (e.payload as { userTurnIndex?: unknown }).userTurnIndex
      if (typeof raw === 'number' && Number.isFinite(raw)) {
        return raw
      }
    }
  }
  return null
}

export function workflowBoundRunId(events?: ConversationEvent[]): string | null {
  if (!events) {
    return null
  }
  for (const e of events) {
    if (e.type === 'workflow_bound' && e.payload && typeof e.payload === 'object') {
      const raw = (e.payload as { workflowRunId?: unknown }).workflowRunId
      if (raw != null && String(raw).length > 0) {
        return String(raw)
      }
    }
  }
  return null
}

/** @deprecated 使用 roundLabelForAssistantReply + 气泡 Tag */
export function workflowBindLabel(events?: ConversationEvent[]): string | null {
  const idx = workflowBoundIndex(events)
  if (idx == null) {
    return null
  }
  return roundLabelForAssistantReply(idx + 1, events)
}