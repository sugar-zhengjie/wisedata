/** 与后端 WorkflowTimelineService.anchorKey 一致 */
export function workflowAnchorKey(message: string | undefined | null): string | undefined {
  if (message == null) return undefined
  const t = message.trim()
  if (!t) return undefined
  return t.length > 80 ? `${t.slice(0, 80)}…` : t
}