import { Avatar, Spin, Tag, Typography } from 'antd'
import { UserOutlined, RobotOutlined } from '@ant-design/icons'
import AgentTag from './AgentTag'
import { RenderConversationEvents } from './EventCards'
import type { ChatTurn } from './types'
import { bubbleMainText, eventsForDisplay } from './bubbleContent'
import {
  assistantTurnShowsWorkflowPanel,
  roundLabelForAssistantReply,
  roundLabelForUserMessage,
  workflowBoundRunId,
} from './workflowUserTurn'
import { formatDateTime } from '../../utils/formatDateTime'
import './workbench.css'

export default function ChatBubble({
  turn,
  selected,
  onSelect,
  conversationRound,
  onRecheckAsk,
  onDirectAsk,
  recheckAskLoading,
  directAskLoading,
}: {
  turn: ChatTurn
  selected?: boolean
  onSelect?: () => void
  /** 第几轮问数（从 1 起），与右侧业务步骤同一编号 */
  conversationRound?: number
  onRecheckAsk?: () => void
  onDirectAsk?: () => void
  recheckAskLoading?: boolean
  directAskLoading?: boolean
}) {
  const isUser = turn.role === 'user'
  const showsWorkflow = !isUser && assistantTurnShowsWorkflowPanel(turn)
  const roundTag =
    conversationRound != null
      ? isUser
        ? roundLabelForUserMessage(conversationRound)
        : showsWorkflow
          ? (() => {
              const runId = workflowBoundRunId(turn.events)
              const runPart = runId ? ` · 流程 ${runId.slice(-6)}` : ''
              return `第 ${conversationRound} 轮 · 执行回复${runPart}`
            })()
          : roundLabelForAssistantReply(conversationRound, turn.events)
      : null
  return (
    <div
      className={`workbench-bubble-row ${isUser ? 'workbench-bubble-row--user' : ''} ${showsWorkflow ? 'workbench-bubble-row--workflow' : ''} ${selected ? 'workbench-bubble-row--selected' : ''}`}
      role="button"
      tabIndex={0}
      onClick={onSelect}
      onKeyDown={(e) => {
        if (e.key === 'Enter' || e.key === ' ') onSelect?.()
      }}
    >
      <Avatar
        className="workbench-bubble-avatar"
        icon={isUser ? <UserOutlined /> : <RobotOutlined />}
        style={{
          background: isUser ? '#1677ff' : '#f0f0f0',
          color: isUser ? '#fff' : '#595959',
        }}
      />
      <div className={`workbench-bubble ${isUser ? 'workbench-bubble--user' : 'workbench-bubble--assistant'}`}>
        {turn.createdAt ? (
          <Typography.Text type="secondary" style={{ fontSize: 12, display: 'block', marginBottom: 4 }}>
            {formatDateTime(turn.createdAt)}
          </Typography.Text>
        ) : null}
        {!isUser && (
          <div className="workbench-bubble-meta">
            <AgentTag agent={turn.agentUsed} />
            {turn.streaming || turn.pendingDispatch ? (
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                <Spin size="small" style={{ marginRight: 6 }} />
                {turn.pendingDispatch ? '流程处理中…' : '生成中…'}
              </Typography.Text>
            ) : null}
          </div>
        )}
        {roundTag ? (
          <Tag style={{ marginBottom: 6 }} color={isUser ? 'blue' : 'default'}>
            {roundTag}
          </Tag>
        ) : null}
        {(() => {
          const main = bubbleMainText(turn)
          if (!main && !isUser && !turn.streaming) {
            return null
          }
          return (
            <Typography.Paragraph style={{ marginBottom: 0, whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>
              {main || (turn.streaming ? ' ' : isUser ? turn.content || ' ' : ' ')}
            </Typography.Paragraph>
          )
        })()}
        {!isUser ? (
          <RenderConversationEvents
            events={eventsForDisplay(turn.events)}
            jobRefs={turn.platformJobRefs}
            onRecheckAsk={onRecheckAsk}
            onDirectAsk={onDirectAsk}
            recheckAskLoading={recheckAskLoading}
            directAskLoading={directAskLoading}
            askActionsRoundLabel={conversationRound != null ? `第 ${conversationRound} 轮` : undefined}
          />
        ) : null}
      </div>
    </div>
  )
}