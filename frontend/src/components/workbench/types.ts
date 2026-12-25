import type { ConversationEvent, PlatformJobRef } from '../../api/types'

export type ChatTurn = {
  id: string
  role: 'user' | 'assistant'
  content: string
  agentUsed?: string
  events?: ConversationEvent[]
  platformJobRefs?: PlatformJobRef[]
  uiHints?: Record<string, unknown>
  streaming?: boolean
  /** 本地占位：等待服务端写入助手回复 */
  pendingDispatch?: boolean
  createdAt?: string
}

export type WorkbenchContext = {
  sessionKey: string | null
  lastAgent?: string
  lastLink?: string
  lastJobs?: PlatformJobRef[]
}