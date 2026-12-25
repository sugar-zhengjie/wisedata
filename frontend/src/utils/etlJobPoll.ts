import { etlApi } from '../api'
import type { JobDetailResponse } from '../api/types'

const TERMINAL = new Set(['SUCCESS', 'FAILED', 'CANCELLED'])

/** 轮询直到作业离开 RUNNING/PENDING（默认最多约 6 分钟） */
export async function pollJobUntilFinished(
  runId: number,
  options?: { intervalMs?: number; maxAttempts?: number },
): Promise<JobDetailResponse> {
  const intervalMs = options?.intervalMs ?? 2000
  const maxAttempts = options?.maxAttempts ?? 180
  for (let i = 0; i < maxAttempts; i++) {
    const detail = await etlApi.getJob(runId)
    const st = detail.jobRun.status
    if (st && TERMINAL.has(st)) {
      return detail
    }
    if (st && st !== 'RUNNING' && st !== 'PENDING') {
      return detail
    }
    await new Promise((r) => setTimeout(r, intervalMs))
  }
  throw new Error('作业仍在执行，请到「ETL 作业」查看进度与节点日志')
}