import type { EtlJobRun } from '../../api/types'

/** 列表 Tooltip / 副文案：当前节点或失败节点说明 */
export function etlJobProgressHint(job: EtlJobRun): string | undefined {
  const name = job.progressNodeName || job.progressNodeKey
  if (job.status === 'RUNNING' || job.status === 'PENDING') {
    if (name) {
      return `正在执行节点：${name}${job.progressNodeKey && job.progressNodeKey !== name ? ` (${job.progressNodeKey})` : ''}`
    }
    return '全量执行中，节点状态同步中…'
  }
  if (job.status === 'FAILED') {
    if (name) {
      const err = job.progressNodeError || job.errorMsg
      return err ? `失败节点：${name}\n${err}` : `失败节点：${name}`
    }
    return job.errorMsg
  }
  return undefined
}

export function etlJobProgressInline(job: EtlJobRun): string | undefined {
  const name = job.progressNodeName || job.progressNodeKey
  if (!name) return undefined
  if (job.status === 'RUNNING' || job.status === 'PENDING') {
    return `→ ${name}`
  }
  if (job.status === 'FAILED') {
    return `✕ ${name}`
  }
  return undefined
}