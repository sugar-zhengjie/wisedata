import { useCallback, useEffect, useRef, useState } from 'react'
import { etlApi } from '../api'
import type { EtlJobRun } from '../api/types'

export function useLatestFullJobs(flowIds: number[]) {
  const [byFlowId, setByFlowId] = useState<Record<number, EtlJobRun>>({})
  const idsKey = flowIds.filter(Boolean).sort((a, b) => a - b).join(',')

  const refresh = useCallback(async () => {
    const ids = idsKey ? idsKey.split(',').map(Number) : []
    if (ids.length === 0) {
      setByFlowId({})
      return
    }
    const entries = await Promise.all(
      ids.map(async (flowId) => {
        const jobs = await etlApi.listJobs({ flowId, page: 1, size: 20 })
        const full = jobs.find((j) => j.runMode === 'FULL')
        return full ? ([flowId, full] as const) : null
      }),
    )
    const next: Record<number, EtlJobRun> = {}
    for (const e of entries) {
      if (e) next[e[0]] = e[1]
    }
    setByFlowId(next)
  }, [idsKey])

  const refreshRef = useRef(refresh)
  refreshRef.current = refresh

  useEffect(() => {
    void refreshRef.current()
  }, [idsKey])

  return { latestFullByFlowId: byFlowId, refreshLatestFullJobs: refresh }
}