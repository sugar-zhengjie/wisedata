import { useCallback, useEffect, useRef, useState } from 'react'
import type { PageResult } from '../api/pagination'
import { DEFAULT_PAGE, DEFAULT_PAGE_SIZE, tablePagination } from '../api/pagination'

export type UsePagedListOptions = {
  /** 为 false 时不发请求（用于 Tab 未激活时） */
  enabled?: boolean
}

export function usePagedList<T>(
  loader: (page: number, size: number) => Promise<PageResult<T>>,
  deps: readonly unknown[] = [],
  options?: UsePagedListOptions,
) {
  const enabled = options?.enabled !== false
  const [records, setRecords] = useState<T[]>([])
  const [total, setTotal] = useState(0)
  const [page, setPage] = useState(DEFAULT_PAGE)
  const [size, setSize] = useState(DEFAULT_PAGE_SIZE)
  const [loading, setLoading] = useState(false)
  const loaderRef = useRef(loader)
  loaderRef.current = loader

  const load = useCallback(
    async (p = page, s = size) => {
      setLoading(true)
      try {
        const res = await loaderRef.current(p, s)
        setRecords(Array.isArray(res.records) ? res.records : [])
        setTotal(typeof res.total === 'number' ? res.total : 0)
        setPage(typeof res.page === 'number' ? res.page : p)
        setSize(typeof res.size === 'number' ? res.size : s)
      } finally {
        setLoading(false)
      }
    },
    [page, size],
  )

  useEffect(() => {
    if (!enabled) {
      return
    }
    void load(DEFAULT_PAGE, size)
    // eslint-disable-next-line react-hooks/exhaustive-deps -- deps drive refetch; size is initial page size
  }, [enabled, size, ...deps])

  const pagination = tablePagination(total, page, size, (p, ps) => {
    void load(p, ps)
  })

  const reload = useCallback(() => load(page, size), [load, page, size])

  return { records, loading, pagination, reload, page, size }
}