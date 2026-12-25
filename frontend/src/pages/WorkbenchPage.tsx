import { useMemo, useRef } from 'react'
import { Input, Spin, Typography } from 'antd'
import WorkbenchContextPanel from '../components/workbench/WorkbenchContextPanel'
import WorkbenchSessionList from '../components/workbench/WorkbenchSessionList'
import ChatBubble from '../components/workbench/ChatBubble'
import ChatComposer from '../components/workbench/ChatComposer'
import { SUGGESTED_PROMPTS } from '../components/workbench/agentMeta'
import '../components/workbench/workbench.css'
import { BRAND } from '../brand'
import { turnOffersAskActions, userQuestionBeforeTurn } from '../components/workbench/askTurnHelpers'
import { conversationRoundForTurn } from '../components/workbench/workflowUserTurn'
import { useWorkbench } from '../hooks/useWorkbench'

export default function WorkbenchPage() {
  const threadRef = useRef<HTMLDivElement>(null)
  const ws = useWorkbench(threadRef)

  const activeFocus = useMemo(() => {
    if (!ws.selectedTurnId) {
      return null
    }
    const idx = ws.turns.findIndex((t) => t.id === ws.selectedTurnId)
    if (idx < 0) {
      return null
    }
    const question = userQuestionBeforeTurn(ws.turns, idx)
    const round = conversationRoundForTurn(ws.turns, idx)
    if (!question || round == null) {
      return null
    }
    return { question, userTurnIndex: round - 1, round }
  }, [ws.turns, ws.selectedTurnId])

  const showWelcome = ws.turns.length === 0

  return (
    <div className="workbench-workspace">
      <WorkbenchSessionList
        sessions={ws.sessions}
        activeKey={ws.sessionKey}
        onSelect={(key) => {
          if (key !== ws.sessionKey) {
            void ws.openSession(key).then(() => ws.syncSessionInUrl(key))
          }
        }}
        onNew={() => {
          void ws.startNewSession()
        }}
        onDelete={(key) => {
          void ws.deleteSession(key)
        }}
      />
      <div className="workbench-main">
        <div className="workbench-hero">
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            {BRAND.shortAssistant}
          </Typography.Text>
          {ws.editingTitle ? (
            <Input
              className="workbench-session-name-input"
              value={ws.titleDraft}
              onChange={(e) => ws.setTitleDraft(e.target.value)}
              onBlur={() => void ws.commitSessionTitle()}
              onPressEnter={() => void ws.commitSessionTitle()}
              maxLength={256}
              autoFocus
              style={{ fontSize: 22, fontWeight: 600, marginTop: 4 }}
            />
          ) : (
            <Typography.Title
              level={3}
              className="workbench-hero-title workbench-session-name"
              style={{ marginTop: 4, cursor: ws.sessionKey ? 'text' : 'default' }}
              title={ws.sessionKey ? '点击重命名会话' : undefined}
              onClick={() => {
                if (ws.sessionKey) {
                  ws.setTitleDraft(ws.sessionTitle)
                  ws.setEditingTitle(true)
                }
              }}
            >
              {ws.sessionTitle}
            </Typography.Title>
          )}
          <Typography.Paragraph type="secondary" style={{ marginBottom: 0 }}>
            问数 · 「直接问数」在<strong>该轮助手回复下方</strong>（与 Tag「第 N 轮」同一气泡），不必去右侧找第四问
          </Typography.Paragraph>
        </div>

        {showWelcome ? (
          <div className="workbench-chips">
            {SUGGESTED_PROMPTS.map((p) => (
              <button key={p} type="button" className="workbench-chip" onClick={() => ws.setInput(p)}>
                {p}
              </button>
            ))}
          </div>
        ) : null}

        <div className="workbench-thread" ref={threadRef}>
          {ws.threadLoading ? (
            <div style={{ display: 'block', textAlign: 'center', padding: 32 }}>
              <Spin tip="加载会话…" />
            </div>
          ) : null}
          {!ws.threadLoading && showWelcome ? (
            <Typography.Text type="secondary">选择上方示例，或直接输入问题。</Typography.Text>
          ) : null}
          {!ws.threadLoading
            ? ws.turns.map((t, i) => {
                const conversationRound = conversationRoundForTurn(ws.turns, i) ?? undefined
                const question = userQuestionBeforeTurn(ws.turns, i)
                const userIdx = conversationRound != null ? conversationRound - 1 : undefined
                const askHandlers =
                  turnOffersAskActions(t) && question && userIdx != null
                    ? {
                        onRecheck: () => {
                          ws.selectWorkflowTurn(t.id, i)
                          void ws.handleRecheckAsk(question, userIdx)
                        },
                        onDirect: () => {
                          ws.selectWorkflowTurn(t.id, i)
                          void ws.handleDirectAsk(question, userIdx)
                        },
                      }
                    : null
                return (
                  <ChatBubble
                    key={t.id}
                    turn={t}
                    selected={ws.selectedTurnId === t.id}
                    onSelect={() => ws.selectWorkflowTurn(t.id, i)}
                    conversationRound={conversationRound}
                    onRecheckAsk={askHandlers?.onRecheck}
                    onDirectAsk={askHandlers?.onDirect}
                    recheckAskLoading={ws.recheckAskLoading}
                    directAskLoading={ws.directAskLoading}
                  />
                )
              })
            : null}
        </div>

        <div className="workbench-composer-wrap">
          <ChatComposer
            value={ws.input}
            onChange={ws.setInput}
            onSend={ws.sendSync}
            onSendStream={ws.sendStream}
            loading={ws.loading}
            composerLocked={ws.composerLocked}
            statusHint={ws.composerStatusHint}
            streamMode={ws.streamMode}
            onStreamModeChange={ws.setStreamMode}
            autoCreateWarehouse={ws.autoCreateWarehouse}
            onAutoCreateWarehouseChange={ws.setAutoCreateWarehouse}
          />
        </div>
      </div>

      <WorkbenchContextPanel
        context={{ ...ws.ctx, sessionKey: ws.sessionKey }}
        workflowRefreshToken={ws.workflowRefreshToken}
        workflowUserTurn={ws.workflowUserTurn}
        workflowFocusQuestion={activeFocus?.question}
        workflowFocusUserTurnIndex={activeFocus?.userTurnIndex}
        pollingEnabled={Boolean(ws.workbenchVisible && ws.workflowUserTurn)}
        onWorkflowAssistantResponse={(res) => {
          const key = ws.sessionKey
          if (key) {
            void ws.refreshTurnsFromServer(key, { selectLastAssistant: true, applyResponse: res }).then(() =>
              ws.refreshSessions(),
            )
          }
        }}
      />
    </div>
  )
}