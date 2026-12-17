import { useCallback, useEffect, useRef, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { Spin, Typography } from 'antd'
import { conversationApi } from '../api'
import { getApiKey } from '../api/client'
import type { AgentResponse, ConversationEvent, PlatformJobRef } from '../api/types'
import BuddyContextPanel from '../components/buddy/BuddyContextPanel'
import BuddySessionList from '../components/buddy/BuddySessionList'
import ChatBubble from '../components/buddy/ChatBubble'
import ChatComposer from '../components/buddy/ChatComposer'
import { SUGGESTED_PROMPTS } from '../components/buddy/agentMeta'
import type { BuddyContext, ChatTurn } from '../components/buddy/types'
import type { ConversationMessage, ConversationSessionItem } from '../api/types'
import '../components/buddy/buddy.css'
import { BRAND } from '../brand'

const LAST_SESSION_KEY = 'wisedata.buddy.sessionKey'

let turnId = 0
function nextId() {
  return String(++turnId)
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
    id: nextId(),
    role: m.role === 'user' ? 'user' : 'assistant',
    content: m.content ?? '',
    agentUsed: m.agentType,
    events: parseEvents(m.eventsJson),
  }
}

function mapResponse(res: AgentResponse): Partial<ChatTurn> {
  const link = typeof res.uiHints?.link === 'string' ? res.uiHints.link : undefined
  return {
    content: res.replyText ?? '',
    agentUsed: res.agentUsed,
    events: res.events as ConversationEvent[] | undefined,
    platformJobRefs: res.platformJobRefs as PlatformJobRef[] | undefined,
    uiHints: res.uiHints,
    ...(link ? { uiHints: { ...res.uiHints, link } } : {}),
  }
}

export default function BuddyPage() {
  const [searchParams] = useSearchParams()
  const [sessionKey, setSessionKey] = useState<string | null>(null)
  const [sessions, setSessions] = useState<ConversationSessionItem[]>([])
  const [input, setInput] = useState('')
  const [turns, setTurns] = useState<ChatTurn[]>([])
  const [loading, setLoading] = useState(false)
  const [streamMode, setStreamMode] = useState(false)
  const [ctx, setCtx] = useState<BuddyContext>({ sessionKey: null })
  const [awaitingPlannerResume, setAwaitingPlannerResume] = useState(false)
  const [workflowRefreshToken, setWorkflowRefreshToken] = useState(0)
  const threadRef = useRef<HTMLDivElement>(null)
  const streamRef = useRef<EventSource | null>(null)
  const syncedMsgCountRef = useRef(0)
  const loadGenRef = useRef(0)

  const scrollToBottom = () => {
    requestAnimationFrame(() => {
      threadRef.current?.scrollTo({ top: threadRef.current.scrollHeight, behavior: 'smooth' })
    })
  }

  const refreshSessions = useCallback(async () => {
    const list = await conversationApi.listSessions()
    setSessions(list)
    return list
  }, [])

  const openSession = useCallback(async (key: string) => {
    const gen = ++loadGenRef.current
    streamRef.current?.close()
    setSessionKey(key)
    setCtx({ sessionKey: key })
    setTurns([])
    setAwaitingPlannerResume(false)
    syncedMsgCountRef.current = 0
    localStorage.setItem(LAST_SESSION_KEY, key)
    const messages = await conversationApi.listMessages(key)
    if (gen !== loadGenRef.current) return
    setTurns(messages.map(messageToTurn))
    syncedMsgCountRef.current = messages.length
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
    setAwaitingPlannerResume(awaiting && !resumed)
    setWorkflowRefreshToken((n) => n + 1)
  }, [])

  const startNewSession = useCallback(async () => {
    const s = await conversationApi.createSession()
    const item: ConversationSessionItem = {
      sessionKey: s.sessionKey,
      title: '新会话',
      messageCount: 0,
      updatedAt: new Date().toISOString(),
    }
    setSessions((prev) => [item, ...prev.filter((x) => x.sessionKey !== s.sessionKey)])
    loadGenRef.current += 1
    streamRef.current?.close()
    setSessionKey(s.sessionKey)
    setCtx({ sessionKey: s.sessionKey })
    setTurns([])
    setAwaitingPlannerResume(false)
    syncedMsgCountRef.current = 0
    localStorage.setItem(LAST_SESSION_KEY, s.sessionKey)
    return s.sessionKey
  }, [])

  useEffect(() => {
    let cancelled = false
    void (async () => {
      try {
        const list = await conversationApi.listSessions()
        if (cancelled) return
        setSessions(list)
        const requested = searchParams.get('session')
        const saved = localStorage.getItem(LAST_SESSION_KEY)
        const pick = requested
          ?? list.find((s) => s.sessionKey === saved)?.sessionKey
          ?? list[0]?.sessionKey
        if (pick) {
          await openSession(pick)
        }
      } catch {
        /* 列表失败时仍可新建会话 */
      }
    })()
    return () => {
      cancelled = true
      streamRef.current?.close()
    }
  }, [openSession, searchParams])

  const applyAssistantContext = (res: AgentResponse) => {
    const link = typeof res.uiHints?.link === 'string' ? res.uiHints.link : undefined
    const awaiting = res.events?.some(
      (e) =>
        e.type === 'flow_draft_ready' &&
        (e.payload as { awaitingResume?: boolean } | undefined)?.awaitingResume === true,
    )
    if (awaiting) {
      setAwaitingPlannerResume(true)
    }
    setCtx((c) => ({
      ...c,
      lastAgent: res.agentUsed,
      lastLink: link,
      lastJobs: res.platformJobRefs as PlatformJobRef[] | undefined,
    }))
  }

  useEffect(() => {
    if (!sessionKey || !awaitingPlannerResume) return
    const tick = async () => {
      try {
        const messages = await conversationApi.listMessages(sessionKey)
        if (messages.length <= syncedMsgCountRef.current) return
        const tail = messages.slice(syncedMsgCountRef.current)
        const newTurns: ChatTurn[] = tail.map((m) => ({
          id: nextId(),
          role: m.role === 'user' ? 'user' : 'assistant',
          content: m.content ?? '',
          agentUsed: m.agentType,
          events: parseEvents(m.eventsJson),
        }))
        setTurns((prev) => [...prev, ...newTurns])
        syncedMsgCountRef.current = messages.length
        const resumed = tail.some((m) => {
          const evs = parseEvents(m.eventsJson)
          return evs?.some((e) => e.type === 'analytics_resumed' || e.type === 'analytics_resume_failed')
        })
        if (resumed) {
          setAwaitingPlannerResume(false)
          scrollToBottom()
        }
      } catch {
        /* ignore poll errors */
      }
    }
    const id = window.setInterval(tick, 8000)
    void tick()
    return () => window.clearInterval(id)
  }, [sessionKey, awaitingPlannerResume])

  const sendSync = async () => {
    if (!input.trim()) return
    const text = input.trim()
    const key = sessionKey ?? (await startNewSession())
    if (!key) return
    setTurns((prev) => [...prev, { id: nextId(), role: 'user', content: text }])
    setInput('')
    setLoading(true)
    scrollToBottom()
    try {
      const res = await conversationApi.sendMessage(key, text)
      syncedMsgCountRef.current += 2
      const mapped = mapResponse(res)
      setTurns((prev) => [
        ...prev,
        {
          id: nextId(),
          role: 'assistant',
          content: mapped.content ?? '',
          agentUsed: mapped.agentUsed,
          events: mapped.events,
          platformJobRefs: mapped.platformJobRefs,
          uiHints: mapped.uiHints,
        },
      ])
      applyAssistantContext(res)
      setWorkflowRefreshToken((n) => n + 1)
      void refreshSessions()
    } finally {
      setLoading(false)
      scrollToBottom()
    }
  }

  const sendStream = async () => {
    if (!input.trim()) return
    const text = input.trim()
    const key = sessionKey ?? (await startNewSession())
    if (!key) return
    const assistantId = nextId()
    setTurns((prev) => [
      ...prev,
      { id: nextId(), role: 'user', content: text },
      { id: assistantId, role: 'assistant', content: '', streaming: true },
    ])
    setInput('')
    scrollToBottom()
    streamRef.current?.close()
    const q = new URLSearchParams({ message: text, triggerBy: 'ui', apiKey: getApiKey() })
    const es = new EventSource(`/api/conversation/sessions/${key}/stream?${q}`)
    streamRef.current = es
    let accumulated = ''
    const finish = () => {
      es.close()
      setTurns((prev) =>
        prev.map((t) => (t.id === assistantId ? { ...t, streaming: false } : t)),
      )
      setWorkflowRefreshToken((n) => n + 1)
      void refreshSessions()
    }
    es.onmessage = (ev) => {
      accumulated = ev.data
      setTurns((prev) =>
        prev.map((t) => (t.id === assistantId ? { ...t, content: accumulated, streaming: true } : t)),
      )
      scrollToBottom()
    }
    es.addEventListener('chart_spec', () => finish())
    es.addEventListener('job_started', () => finish())
    es.onerror = () => finish()
  }

  const showWelcome = turns.length === 0

  return (
    <div className="buddy-workspace">
      <BuddySessionList
        sessions={sessions}
        activeKey={sessionKey}
        onSelect={(key) => {
          if (key !== sessionKey) void openSession(key)
        }}
        onNew={() => {
          void startNewSession()
        }}
      />
      <div className="buddy-main">
        <div className="buddy-hero">
          <Typography.Title level={3} className="buddy-hero-title">
            {BRAND.shortAssistant}
          </Typography.Title>
          <Typography.Paragraph type="secondary" style={{ marginBottom: 0 }}>
            问数 Workflow · 规划/澄清/建仓/审批/续跑；ETL 清洗只是其中一环（衍生草案见「数据清洗 ETL」列表）
          </Typography.Paragraph>
        </div>

        {showWelcome ? (
          <div className="buddy-chips">
            {SUGGESTED_PROMPTS.map((p) => (
              <button key={p} type="button" className="buddy-chip" onClick={() => setInput(p)}>
                {p}
              </button>
            ))}
          </div>
        ) : null}

        <div className="buddy-thread" ref={threadRef}>
          {showWelcome ? (
            <Typography.Text type="secondary">选择上方示例，或直接输入问题。</Typography.Text>
          ) : null}
          {turns.map((t) => (
            <ChatBubble key={t.id} turn={t} />
          ))}
          {loading ? (
            <div style={{ display: 'block', textAlign: 'center', padding: 16 }}>
              <Spin />
            </div>
          ) : null}
          {awaitingPlannerResume ? (
            <Typography.Text type="secondary" style={{ display: 'block', textAlign: 'center', padding: 8 }}>
              等待 ETL FULL 完成后将自动续跑问数…
            </Typography.Text>
          ) : null}
        </div>

        <div className="buddy-composer-wrap">
          <ChatComposer
            value={input}
            onChange={setInput}
            onSend={sendSync}
            onSendStream={sendStream}
            loading={loading}
            streamMode={streamMode}
            onStreamModeChange={setStreamMode}
          />
        </div>
      </div>

      <BuddyContextPanel
        context={{ ...ctx, sessionKey }}
        workflowRefreshToken={workflowRefreshToken}
      />
    </div>
  )
}