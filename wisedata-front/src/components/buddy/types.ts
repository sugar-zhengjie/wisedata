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
}

export type BuddyContext = {
  sessionKey: string | null
  lastAgent?: string
  lastLink?: string
  lastJobs?: PlatformJobRef[]
}