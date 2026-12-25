import { useCallback, useEffect, useRef, useSyncExternalStore } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { message } from 'antd'
import { conversationApi } from '../api'
import { getApiKey, isHttpTimeoutError } from '../api/client'
import type { AgentResponse, ConversationEvent, PlatformJobRef } from '../api/types'
import type { ChatTurn } from '../components/workbench/types'
import type { ConversationMessage, ConversationSessionItem } from '../api/types'
import {
  assistantTurnShowsWorkflowPanel,
  conversationRoundForTurn,
  lastWorkflowAssistantTurnId,
  workflowUserTurnForSelection,
} from '../components/workbench/workflowUserTurn'
import { userQuestionBeforeTurn } from '../components/workbench/askTurnHelpers'
import { workbenchStore } from '../stores/workbenchStore'
import { useWorkbenchVisible } from '../context/workbenchVisibility'

const LAST_SESSION_KEY = 'wisedata.workbench.sessionKey'
const COMPOSER_DRAFT_KEY = 'wisedata.workbench.composerDraft'
const STREAM_MODE_KEY = 'wisedata.workbench.streamMode'
const AUTO_CREATE_WAREHOUSE_KEY = 'wisedata.workbench.autoCreateWarehouse'

const LEGACY_PREFIX = 'wisedata.buddy.'

/** 从旧内部代号存储键迁移到 workbench 键（一次性） */
function migrateLegacyWorkbenchStorage() {
  const migrate = (storage: Storage, suffix: string) => {
    const next = `wisedata.workbench.${suffix}`
    const leg = `${LEGACY_PREFIX}${suffix}`
    if (storage.getItem(next) != null) return
    const old = storage.getItem(leg)
    if (old == null) return
    try {
      storage.setItem(next, old)
      storage.removeItem(leg)
    } catch {
      /* quota */
    }
  }
  migrate(localStorage, 'sessionKey')
  migrate(localStorage, 'autoCreateWarehouse')
  migrate(sessionStorage, 'composerDraft')
  migrate(sessionStorage, 'streamMode')
}

type ComposerDraft = {
  sessionKey: string | null
  input: string
}

function readComposerDraft(): ComposerDraft {
  try {
    const raw = sessionStorage.getItem(COMPOSER_DRAFT_KEY)
    if (!raw) return { sessionKey: null, input: '' }
    const parsed = JSON.parse(raw) as ComposerDraft
    return {
      sessionKey: parsed.sessionKey ?? null,
      input: typeof parsed.input === 'string' ? parsed.input : '',
    }
  } catch {
    return { sessionKey: null, input: '' }
  }
}

function writeComposerDraft(draft: ComposerDraft) {
  try {
    sessionStorage.setItem(COMPOSER_DRAFT_KEY, JSON.stringify(draft))
  } catch {
    /* quota */
  }
}

function readStreamMode(): boolean {
  try {
    return sessionStorage.getItem(STREAM_MODE_KEY) === '1'
  } catch {
    return false
  }
}

function writeStreamMode(stream: boolean) {
  try {
    sessionStorage.setItem(STREAM_MODE_KEY, stream ? '1' : '0')
  } catch {
    /* ignore */
  }
}

function readAutoCreateWarehouse(): boolean {
  try {
    const v = localStorage.getItem(AUTO_CREATE_WAREHOUSE_KEY)
    if (v === null) return false
    return v !== '0'
  } catch {
    return false
  }
}

function writeAutoCreateWarehouse(on: boolean) {
  try {
    localStorage.setItem(AUTO_CREATE_WAREHOUSE_KEY, on ? '1' : '0')
  } catch {
    /* ignore */
  }
}

let turnId = 0
function nextId() {
  return String(++turnId)
}

function dispatchPendingHint(autoCreateWarehouse: boolean) {
  if (autoCreateWarehouse) {
    return `已提交，正在按正常流程处理…

· 自动入仓：理解意图 → 数仓检查 / 规划 → ETL 入仓 → 问数出图
· 完成前请勿重复发送；本对话将自动更新结果

（复杂问题首次运行可能需要数分钟）`
  }
  return `已提交，正在问数处理…

· 轻量模式：直接编译查询并出图
· 完成前请勿重复发送`
}

function isConversationBusy() {
  const s = workbenchStore.getState()
  return (
    s.loading
    || s.streamActive
    || s.awaitingServerReply
    || s.recheckAskLoading
    || s.directAskLoading
    || s.threadLoading
  )
}

function parseEvents(eventsJson?: string): ConversationEvent[] | undefined {
  if (!eventsJson) return undefined
  try {
    const parsed = JSON.parse(eventsJson) as ConversationEvent[]
    return Array.isArray(parsed) ? parsed : undefined
  } catch {
    return undefined
  }
}

function messageToTurn(m: ConversationMessage): ChatTurn {
  return {
    id: m.id != null ? `msg-${m.id}` : nextId(),
    role: m.role === 'user' ? 'user' : 'assistant',
    content: m.content ?? '',
    agentUsed: m.agentType,
    events: parseEvents(m.eventsJson),
    createdAt: m.createdAt,
  }
}

export function useWorkbench(threadRef: React.RefObject<HTMLDivElement | null>) {
  useSyncExternalStore(workbenchStore.subscribe, workbenchStore.getState, workbenchStore.getState)

  const [searchParams] = useSearchParams()
  const navigate = useNavigate()
  const sessionParam = searchParams.get('session')
  const workbenchVisible = useWorkbenchVisible()

  const streamRef = useRef<EventSource | null>(null)
  const syncedMsgCountRef = useRef(0)
  const dispatchBaselineMsgCountRef = useRef(0)
  const loadGenRef = useRef(0)
  const bootedRef = useRef(false)

  const {
    sessionKey,
    sessions,
    input,
    turns,
    loading,
    threadLoading,
    streamMode,
    streamActive,
    autoCreateWarehouse,
    ctx,
    awaitingPlannerResume,
    workflowRefreshToken,
    selectedTurnId,
    sessionTitle,
    titleDraft,
    editingTitle,
    recheckAskLoading,
    directAskLoading,
    awaitingServerReply,
  } = workbenchStore.getState()

  const scrollToBottom = () => {
    requestAnimationFrame(() => {
      threadRef.current?.scrollTo({ top: threadRef.current.scrollHeight, behavior: 'smooth' })
    })
  }

  const syncSessionInUrl = useCallback(
    (key: string) => {
      if (sessionParam === key) return
      navigate(`/workbench?session=${encodeURIComponent(key)}`, { replace: true })
    },
    [navigate, sessionParam],
  )

  const refreshSessions = useCallback(async () => {
    const list = await conversationApi.listSessions()
    const { editingTitle: editing, sessionKey: key } = workbenchStore.getState()
    workbenchStore.setState((prev) => {
      const next = { ...prev, sessions: list }
      if (key) {
        const cur = list.find((s) => s.sessionKey === key)
        if (cur?.title && !editing) {
          next.sessionTitle = cur.title
          next.titleDraft = cur.title
        }
      }
      return next
    })
    return list
  }, [])

  const applySessionMeta = useCallback((meta: ConversationSessionItem) => {
    const t = meta.title?.trim() || '问数会话'
    workbenchStore.setState((prev) => ({
      sessionTitle: t,
      titleDraft: t,
      sessions: [meta, ...prev.sessions.filter((x) => x.sessionKey !== meta.sessionKey)],
    }))
  }, [])

  const applyAssistantContext = useCallback((res: AgentResponse) => {
    const link = typeof res.uiHints?.link === 'string' ? res.uiHints.link : undefined
    const awaiting = res.events?.some(
      (e) =>
        e.type === 'flow_draft_ready' &&
        (e.payload as { awaitingResume?: boolean } | undefined)?.awaitingResume === true,
    )
    workbenchStore.setState((prev) => ({
      awaitingPlannerResume: awaiting ? true : prev.awaitingPlannerResume,
      ctx: {
        ...prev.ctx,
        lastAgent: res.agentUsed,
        lastLink: link,
        lastJobs: res.platformJobRefs as PlatformJobRef[] | undefined,
      },
    }))
  }, [])

  const refreshTurnsFromServer = useCallback(
    async (
      key: string,
      opts?: { selectTurnId?: string | null; selectLastAssistant?: boolean; applyResponse?: AgentResponse },
    ) => {
      const messages = await conversationApi.listMessages(key)
      syncedMsgCountRef.current = messages.length
      const loaded = messages.map(messageToTurn)
      let selected = opts?.selectTurnId
      if (opts?.selectLastAssistant) {
        selected = lastWorkflowAssistantTurnId(loaded) ?? null
      }
      if (selected === undefined) {
        selected = workbenchStore.getState().selectedTurnId
      }
      workbenchStore.setState((prev) => ({
        turns: loaded,
        selectedTurnId: selected ?? null,
        workflowRefreshToken: prev.workflowRefreshToken + 1,
      }))
      if (opts?.applyResponse) {
        applyAssistantContext(opts.applyResponse)
      }
      scrollToBottom()
    },
    [applyAssistantContext],
  )

  const selectWorkflowTurn = useCallback(
    (turnId: string, turnIndex: number) => {
      const turns = workbenchStore.getState().turns
      const turn = turns[turnIndex]
      const showsWorkflow = turn != null && assistantTurnShowsWorkflowPanel(turn)
      workbenchStore.setState((prev) => ({
        selectedTurnId: turnId,
        workflowRefreshToken: showsWorkflow ? prev.workflowRefreshToken + 1 : prev.workflowRefreshToken,
      }))
      if (!showsWorkflow) {
        return
      }
      const key = workbenchStore.getState().sessionKey
      const question = userQuestionBeforeTurn(turns, turnIndex)
      const round = conversationRoundForTurn(turns, turnIndex)
      if (key && question && round != null) {
        void conversationApi.focusWorkflowRound(key, { question, userTurnIndex: round - 1 })
      }
    },
    [],
  )

  const openSession = useCallback(
    async (key: string) => {
      const gen = ++loadGenRef.current
      streamRef.current?.close()
      workbenchStore.setState({
        streamActive: false,
        sessionKey: key,
        ctx: { sessionKey: key },
        editingTitle: false,
        turns: [],
        awaitingPlannerResume: false,
        awaitingServerReply: false,
        selectedTurnId: null,
        threadLoading: true,
      })
      syncedMsgCountRef.current = 0
      localStorage.setItem(LAST_SESSION_KEY, key)
      const draft = readComposerDraft()
      if (draft.sessionKey === key && draft.input) {
        workbenchStore.setState({ input: draft.input })
      }
      try {
        const meta = await conversationApi.getSession(key)
        if (gen === loadGenRef.current) {
          applySessionMeta(meta)
        }
      } catch {
        /* ignore */
      }
      let messages: ConversationMessage[] = []
      try {
        messages = await conversationApi.listMessages(key)
      } catch {
        if (gen === loadGenRef.current) {
          workbenchStore.setState({ threadLoading: false })
          message.error('加载会话消息失败，请稍后重试')
        }
        return
      }
      if (gen !== loadGenRef.current) return
      const loaded = messages.map(messageToTurn)
      const awaiting = messages.some((m) =>
        parseEvents(m.eventsJson)?.some(
          (e) =>
            e.type === 'flow_draft_ready' &&
            (e.payload as { awaitingResume?: boolean } | undefined)?.awaitingResume === true,
        ),
      )
      const resumed = messages.some((m) =>
        parseEvents(m.eventsJson)?.some(
          (e) => e.type === 'analytics_resumed' || e.type === 'analytics_resume_failed',
        ),
      )
      workbenchStore.setState({
        turns: loaded,
        selectedTurnId: null,
        awaitingPlannerResume: awaiting && !resumed,
        workflowRefreshToken: workbenchStore.getState().workflowRefreshToken + 1,
        threadLoading: false,
      })
      syncedMsgCountRef.current = messages.length
    },
    [applySessionMeta],
  )

  const commitSessionTitle = useCallback(async () => {
    const { sessionKey: key, titleDraft: draft, sessionTitle: title } = workbenchStore.getState()
    if (!key) return
    const next = draft.trim()
    if (!next) {
      message.warning('会话名称不能为空')
      workbenchStore.setState({ titleDraft: title, editingTitle: false })
      return
    }
    if (next === title) {
      workbenchStore.setState({ editingTitle: false })
      return
    }
    try {
      const meta = await conversationApi.renameSession(key, next)
      applySessionMeta(meta)
      workbenchStore.setState({ editingTitle: false })
    } catch {
      message.error('重命名失败')
      workbenchStore.setState({ titleDraft: title, editingTitle: false })
    }
  }, [applySessionMeta])

  const startNewSession = useCallback(async () => {
    const s = await conversationApi.createSession()
    const item: ConversationSessionItem = {
      sessionKey: s.sessionKey,
      title: s.title?.trim() || '新会话',
      messageCount: 0,
      updatedAt: new Date().toISOString(),
    }
    applySessionMeta(item)
    loadGenRef.current += 1
    streamRef.current?.close()
    workbenchStore.setState({
      streamActive: false,
      sessions: [item, ...workbenchStore.getState().sessions.filter((x) => x.sessionKey !== s.sessionKey)],
      sessionKey: s.sessionKey,
      ctx: { sessionKey: s.sessionKey },
      turns: [],
      awaitingPlannerResume: false,
      awaitingServerReply: false,
    })
    syncedMsgCountRef.current = 0
    localStorage.setItem(LAST_SESSION_KEY, s.sessionKey)
    syncSessionInUrl(s.sessionKey)
    return s.sessionKey
  }, [applySessionMeta, syncSessionInUrl])

  const deleteSession = useCallback(
    async (key: string) => {
      try {
        await conversationApi.deleteSession(key)
        const { sessionKey: cur } = workbenchStore.getState()
        workbenchStore.setState((prev) => ({
          sessions: prev.sessions.filter((s) => s.sessionKey !== key),
        }))
        if (cur === key) {
          localStorage.removeItem(LAST_SESSION_KEY)
          loadGenRef.current += 1
          streamRef.current?.close()
          await startNewSession()
        }
        message.success('已删除会话')
      } catch {
        message.error('删除失败')
      }
    },
    [startNewSession],
  )

  const handleRecheckAsk = useCallback(async (question?: string, userTurnIndex?: number) => {
    const key = workbenchStore.getState().sessionKey
    if (!key) return
    if (isConversationBusy()) return
    dispatchBaselineMsgCountRef.current = syncedMsgCountRef.current
    workbenchStore.setState({
      recheckAskLoading: true,
      awaitingServerReply: false,
      workflowRefreshToken: workbenchStore.getState().workflowRefreshToken + 1,
    })
    message.success('已提交再检查，正在处理…')
    try {
      const { autoCreateWarehouse: autoWh } = workbenchStore.getState()
      const opts =
        question && userTurnIndex != null
          ? { question, userTurnIndex, autoCreateWarehouse: autoWh }
          : { autoCreateWarehouse: autoWh }
      const res = await conversationApi.recheckAsk(key, opts)
      const blocked = res.events?.some(
        (e) => e.type === 'clarification_required' || e.type === 'prerequisites_required',
      )
      if (blocked) {
        message.warning('条件尚未满足，请按说明补齐')
      } else if (res.events?.some((e) => e.type === 'ask_recheck_ok')) {
        message.success('检查通过，可点「直接问数」')
      } else {
        message.info('已重新检查')
      }
      workbenchStore.setState({ awaitingServerReply: false })
      await refreshTurnsFromServer(key, { selectLastAssistant: true, applyResponse: res })
      void refreshSessions()
    } catch (e) {
      if (isHttpTimeoutError(e)) {
        workbenchStore.setState((prev) => ({
          awaitingServerReply: true,
          workflowRefreshToken: prev.workflowRefreshToken + 1,
        }))
        message.warning('再检查耗时较长，服务端可能仍在运行；将自动刷新结果。')
      } else {
        message.error(e instanceof Error ? e.message : '再检查问数失败')
      }
    } finally {
      workbenchStore.setState({ recheckAskLoading: false })
    }
  }, [refreshSessions, refreshTurnsFromServer])

  const handleDirectAsk = useCallback(async (question?: string, userTurnIndex?: number) => {
    const key = workbenchStore.getState().sessionKey
    if (!key) return
    if (isConversationBusy()) return
    dispatchBaselineMsgCountRef.current = syncedMsgCountRef.current
    workbenchStore.setState({
      directAskLoading: true,
      awaitingServerReply: false,
      workflowRefreshToken: workbenchStore.getState().workflowRefreshToken + 1,
    })
    message.success('已提交直接问数，正在执行 SQL 与出图…')
    try {
      const { autoCreateWarehouse: autoWh } = workbenchStore.getState()
      const opts =
        question && userTurnIndex != null
          ? { question, userTurnIndex, autoCreateWarehouse: autoWh }
          : { autoCreateWarehouse: autoWh }
      const res = await conversationApi.directAsk(key, opts)
      const blocked = res.events?.some(
        (e) => e.type === 'clarification_required' || e.type === 'prerequisites_required',
      )
      if (blocked) {
        message.warning('条件尚未满足，请先「再检查问数」或按说明补齐')
      } else {
        message.success('问数已执行')
      }
      workbenchStore.setState({ awaitingServerReply: false })
      await refreshTurnsFromServer(key, { selectLastAssistant: true, applyResponse: res })
      void refreshSessions()
    } catch (e) {
      if (isHttpTimeoutError(e)) {
        workbenchStore.setState((prev) => ({
          awaitingServerReply: true,
          workflowRefreshToken: prev.workflowRefreshToken + 1,
        }))
        message.warning('直接问数耗时较长，服务端可能仍在执行；将自动刷新对话与流程。')
      } else {
        message.error(e instanceof Error ? e.message : '直接问数失败')
      }
    } finally {
      workbenchStore.setState({ directAskLoading: false })
    }
  }, [refreshSessions, refreshTurnsFromServer])

  const sendSync = useCallback(async () => {
    if (isConversationBusy()) return
    const { input: raw, sessionKey: key0, autoCreateWarehouse: autoWh0 } = workbenchStore.getState()
    if (!raw.trim()) return
    const text = raw.trim()
    const key = key0 ?? (await startNewSession())
    if (!key) return
    dispatchBaselineMsgCountRef.current = syncedMsgCountRef.current
    const userTurnId = nextId()
    const assistantId = nextId()
    const hint = dispatchPendingHint(autoWh0)
    workbenchStore.setState((prev) => ({
      turns: [
        ...prev.turns,
        { id: userTurnId, role: 'user', content: text },
        { id: assistantId, role: 'assistant', content: hint, pendingDispatch: true },
      ],
      selectedTurnId: null,
      input: '',
      loading: true,
      awaitingServerReply: false,
      workflowRefreshToken: prev.workflowRefreshToken + 1,
    }))
    scrollToBottom()
    message.success('已提交，正在处理…')
    try {
      const { autoCreateWarehouse: autoWh } = workbenchStore.getState()
      const res = await conversationApi.sendMessage(key, text, { autoCreateWarehouse: autoWh })
      workbenchStore.setState({ awaitingServerReply: false })
      await refreshTurnsFromServer(key, { selectLastAssistant: true, applyResponse: res })
      void refreshSessions()
    } catch (e) {
      if (isHttpTimeoutError(e)) {
        workbenchStore.setState((prev) => ({
          awaitingServerReply: true,
          workflowRefreshToken: prev.workflowRefreshToken + 1,
        }))
        message.warning('处理时间较长，服务端可能仍在运行；将自动刷新结果，请勿重复发送。')
      } else {
        workbenchStore.setState((prev) => ({
          turns: prev.turns.filter((t) => !t.pendingDispatch),
          awaitingServerReply: false,
        }))
        const ax = e as { message?: string }
        message.error(ax.message ?? '发送失败')
      }
    } finally {
      workbenchStore.setState({ loading: false })
      scrollToBottom()
    }
  }, [refreshSessions, refreshTurnsFromServer, startNewSession])

  const sendStream = useCallback(async () => {
    if (isConversationBusy()) return
    const { input: raw, sessionKey: key0, autoCreateWarehouse: autoWh0 } = workbenchStore.getState()
    if (!raw.trim()) return
    const text = raw.trim()
    const key = key0 ?? (await startNewSession())
    if (!key) return
    const userTurnId = nextId()
    const assistantId = nextId()
    workbenchStore.setState((prev) => ({
      selectedTurnId: null,
      turns: [
        ...prev.turns,
        { id: userTurnId, role: 'user', content: text },
        {
          id: assistantId,
          role: 'assistant',
          content: dispatchPendingHint(autoWh0),
          streaming: true,
        },
      ],
      input: '',
      streamActive: true,
    }))
    scrollToBottom()
    message.success('已提交，正在处理…')
    streamRef.current?.close()
    const { autoCreateWarehouse: autoWh } = workbenchStore.getState()
    const q = new URLSearchParams({
      message: text,
      triggerBy: 'ui',
      apiKey: getApiKey(),
      autoCreateWarehouse: String(autoWh),
    })
    const es = new EventSource(`/api/conversation/sessions/${key}/stream?${q}`)
    streamRef.current = es
    let accumulated = ''
    const finish = () => {
      es.close()
      workbenchStore.setState((prev) => ({
        streamActive: false,
        turns: prev.turns.map((t) => (t.id === assistantId ? { ...t, streaming: false } : t)),
        workflowRefreshToken: prev.workflowRefreshToken + 1,
      }))
      void refreshSessions()
    }
    es.onmessage = (ev) => {
      accumulated = ev.data
      workbenchStore.setState((prev) => ({
        turns: prev.turns.map((t) =>
          t.id === assistantId ? { ...t, content: accumulated, streaming: true } : t,
        ),
      }))
      scrollToBottom()
    }
    es.addEventListener('chart_spec', () => finish())
    es.addEventListener('job_started', () => finish())
    es.onerror = () => finish()
  }, [refreshSessions, startNewSession])

  useEffect(() => {
    migrateLegacyWorkbenchStorage()
    const draft = readComposerDraft()
    const stream = readStreamMode()
    workbenchStore.setState({
      input: draft.input || workbenchStore.getState().input,
      streamMode: stream,
      autoCreateWarehouse: readAutoCreateWarehouse(),
    })
  }, [])

  useEffect(() => {
    writeComposerDraft({ sessionKey, input })
  }, [sessionKey, input])

  useEffect(() => {
    writeStreamMode(streamMode)
  }, [streamMode])

  useEffect(() => {
    writeAutoCreateWarehouse(autoCreateWarehouse)
  }, [autoCreateWarehouse])

  useEffect(() => {
    return () => {
      writeComposerDraft({ sessionKey: workbenchStore.getState().sessionKey, input: workbenchStore.getState().input })
      streamRef.current?.close()
    }
  }, [sessionKey, input])

  useEffect(() => {
    if (!workbenchVisible && streamRef.current) {
      /* 离页保留会话，但关闭 SSE；用户回工作台可重发或依赖轮询续跑 */
    }
    if (workbenchVisible && bootedRef.current) {
      void refreshSessions()
    }
  }, [workbenchVisible, refreshSessions])

  useEffect(() => {
    if (bootedRef.current) return
    bootedRef.current = true
    let cancelled = false
    void (async () => {
      try {
        const list = await conversationApi.listSessions()
        if (cancelled) return
        workbenchStore.setState({ sessions: list })
        const fromUrl = new URLSearchParams(window.location.search).get('session')
        const saved = localStorage.getItem(LAST_SESSION_KEY)
        const pick =
          (fromUrl && list.some((s) => s.sessionKey === fromUrl) ? fromUrl : null)
          ?? (saved && list.some((s) => s.sessionKey === saved) ? saved : null)
          ?? list[0]?.sessionKey
        if (pick) {
          await openSession(pick)
          if (!fromUrl || fromUrl !== pick) {
            syncSessionInUrl(pick)
          }
        }
      } catch {
        /* 列表失败时仍可新建会话 */
      }
    })()
    return () => {
      cancelled = true
    }
  }, [openSession, syncSessionInUrl])

  useEffect(() => {
    if (!workbenchVisible || !sessionKey || !awaitingPlannerResume) return
    const tick = async () => {
      try {
        const messages = await conversationApi.listMessages(sessionKey)
        if (messages.length <= syncedMsgCountRef.current) return
        const tail = messages.slice(syncedMsgCountRef.current)
        const resumed = tail.some((m) => {
          const evs = parseEvents(m.eventsJson)
          return evs?.some((e) => e.type === 'analytics_resumed' || e.type === 'analytics_resume_failed')
        })
        await refreshTurnsFromServer(sessionKey, {
          selectTurnId: workbenchStore.getState().selectedTurnId,
        })
        if (resumed) {
          workbenchStore.setState({ awaitingPlannerResume: false })
          scrollToBottom()
        }
      } catch {
        /* ignore poll errors */
      }
    }
    const id = window.setInterval(tick, 8000)
    void tick()
    return () => window.clearInterval(id)
  }, [sessionKey, awaitingPlannerResume, workbenchVisible, refreshTurnsFromServer])

  useEffect(() => {
    if (!workbenchVisible || !sessionKey || !awaitingServerReply) return
    const baseline = dispatchBaselineMsgCountRef.current
    const tick = async () => {
      try {
        const messages = await conversationApi.listMessages(sessionKey)
        if (messages.length <= baseline) return
        await refreshTurnsFromServer(sessionKey, { selectLastAssistant: true })
        workbenchStore.setState((prev) => ({
          awaitingServerReply: false,
          workflowRefreshToken: prev.workflowRefreshToken + 1,
        }))
        message.success('问数已完成')
        void refreshSessions()
        scrollToBottom()
      } catch {
        /* ignore poll errors */
      }
    }
    const id = window.setInterval(tick, 4000)
    void tick()
    return () => window.clearInterval(id)
  }, [sessionKey, awaitingServerReply, workbenchVisible, refreshTurnsFromServer, refreshSessions])

  useEffect(() => {
    const onBeforeUnload = (e: BeforeUnloadEvent) => {
      const {
        loading: ld,
        input: inp,
        streamActive: st,
        awaitingServerReply: pending,
        directAskLoading: directLd,
        recheckAskLoading: recheckLd,
      } = workbenchStore.getState()
      if (ld || st || pending || directLd || recheckLd || inp.trim()) {
        e.preventDefault()
        e.returnValue = ''
      }
    }
    window.addEventListener('beforeunload', onBeforeUnload)
    return () => window.removeEventListener('beforeunload', onBeforeUnload)
  }, [])

  const workflowUserTurn = workflowUserTurnForSelection(turns, selectedTurnId)

  const composerLocked =
    loading
    || threadLoading
    || streamActive
    || awaitingServerReply
    || recheckAskLoading
    || directAskLoading

  const composerStatusHint = directAskLoading
    ? '直接问数执行中（规划 / SQL / 出图），请勿重复点击…'
    : recheckAskLoading
      ? '再检查问数中，请稍候…'
      : loading
        ? autoCreateWarehouse
          ? '自动入仓流程运行中，请稍候…'
          : '问数处理中，请稍候…'
        : awaitingServerReply
          ? '后台仍在处理，将自动刷新；请勿重复发送'
          : streamActive
            ? '流式回复中…'
            : undefined

  return {
    sessionKey,
    sessions,
    input,
    setInput: (v: string) => workbenchStore.setState({ input: v }),
    turns,
    loading,
    threadLoading,
    streamMode,
    setStreamMode: (v: boolean) => workbenchStore.setState({ streamMode: v }),
    autoCreateWarehouse,
    setAutoCreateWarehouse: (v: boolean) => workbenchStore.setState({ autoCreateWarehouse: v }),
    ctx,
    workflowRefreshToken,
    selectedTurnId,
    setSelectedTurnId: (id: string | null) => workbenchStore.setState({ selectedTurnId: id }),
    selectWorkflowTurn,
    sessionTitle,
    titleDraft,
    setTitleDraft: (v: string) => workbenchStore.setState({ titleDraft: v }),
    editingTitle,
    setEditingTitle: (v: boolean) => workbenchStore.setState({ editingTitle: v }),
    recheckAskLoading,
    directAskLoading,
    awaitingServerReply,
    composerLocked,
    composerStatusHint,
    workflowUserTurn,
    openSession,
    syncSessionInUrl,
    startNewSession,
    deleteSession,
    commitSessionTitle,
    handleRecheckAsk,
    handleDirectAsk,
    sendSync,
    sendStream,
    refreshTurnsFromServer,
    refreshSessions,
    workbenchVisible,
  }
}
