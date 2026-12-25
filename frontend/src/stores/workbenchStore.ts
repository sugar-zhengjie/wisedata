import { useSyncExternalStore } from 'react'
import type { WorkbenchContext, ChatTurn } from '../components/workbench/types'
import type { ConversationSessionItem } from '../api/types'

export type WorkbenchState = {
  sessionKey: string | null
  sessions: ConversationSessionItem[]
  input: string
  turns: ChatTurn[]
  loading: boolean
  threadLoading: boolean
  streamMode: boolean
  /** 问数：自动创建数仓（ODS→DWD/ETL）；关闭则轻量出图/看板，不入仓 */
  autoCreateWarehouse: boolean
  ctx: WorkbenchContext
  awaitingPlannerResume: boolean
  workflowRefreshToken: number
  selectedTurnId: string | null
  sessionTitle: string
  titleDraft: string
  editingTitle: boolean
  recheckAskLoading: boolean
  directAskLoading: boolean
  streamActive: boolean
  workflowPipelineBusy: boolean
  /** HTTP 已结束但服务端可能仍在跑编排（超时后轮询） */
  awaitingServerReply: boolean
}

const initialState: WorkbenchState = {
  sessionKey: null,
  sessions: [],
  input: '',
  turns: [],
  loading: false,
  threadLoading: false,
  streamMode: false,
  autoCreateWarehouse: false,
  ctx: { sessionKey: null },
  awaitingPlannerResume: false,
  workflowRefreshToken: 0,
  selectedTurnId: null,
  sessionTitle: '新会话',
  titleDraft: '',
  editingTitle: false,
  recheckAskLoading: false,
  directAskLoading: false,
  streamActive: false,
  workflowPipelineBusy: false,
  awaitingServerReply: false,
}

let state: WorkbenchState = { ...initialState }
const listeners = new Set<() => void>()

export type WorkbenchActivitySnapshot = {
  busy: boolean
  label: string
  sessionKey: string | null
}

/** useSyncExternalStore 要求 getSnapshot 引用稳定，否则无限重渲染 */
let cachedActivity: WorkbenchActivitySnapshot = { busy: false, label: '问数进行中', sessionKey: null }

function refreshActivityCache() {
  const next = selectWorkbenchActivity(state)
  if (
    cachedActivity.busy === next.busy
    && cachedActivity.label === next.label
    && cachedActivity.sessionKey === next.sessionKey
  ) {
    return
  }
  cachedActivity = next
}

function emit() {
  refreshActivityCache()
  listeners.forEach((l) => l())
}

function setState(patch: Partial<WorkbenchState> | ((prev: WorkbenchState) => Partial<WorkbenchState>)) {
  const next = typeof patch === 'function' ? patch(state) : patch
  state = { ...state, ...next }
  emit()
}

export const workbenchStore = {
  getState: () => state,
  subscribe: (listener: () => void) => {
    listeners.add(listener)
    return () => listeners.delete(listener)
  },
  setState,
  reset: () => {
    state = { ...initialState }
    refreshActivityCache()
    emit()
  },
}

export function getWorkbenchActivitySnapshot(): WorkbenchActivitySnapshot {
  return cachedActivity
}

export function useWorkbenchState(): WorkbenchState {
  return useSyncExternalStore(
    workbenchStore.subscribe,
    workbenchStore.getState,
    workbenchStore.getState,
  )
}

/** 顶栏问数/ETL 进行中横幅用 */
export function selectWorkbenchActivity(s: WorkbenchState): WorkbenchActivitySnapshot {
  const busy =
    s.loading
    || s.threadLoading
    || s.streamActive
    || s.awaitingPlannerResume
    || s.recheckAskLoading
    || s.directAskLoading
    || s.workflowPipelineBusy
    || s.awaitingServerReply
  const parts: string[] = []
  if (s.threadLoading) parts.push('加载会话')
  else if (s.loading) parts.push('问数处理中')
  else if (s.awaitingServerReply) parts.push('后台处理中')
  else if (s.streamActive) parts.push('流式回复中')
  else if (s.workflowPipelineBusy) parts.push('问数 / ETL 流水线进行中')
  else if (s.awaitingPlannerResume) parts.push('规划续跑中')
  else if (s.recheckAskLoading) parts.push('再检查问数')
  else if (s.directAskLoading) parts.push('直接问数')
  return {
    busy,
    label: parts[0] ?? '问数进行中',
    sessionKey: s.sessionKey,
  }
}

export function useWorkbenchActivity() {
  return useSyncExternalStore(
    workbenchStore.subscribe,
    getWorkbenchActivitySnapshot,
    getWorkbenchActivitySnapshot,
  )
}

refreshActivityCache()