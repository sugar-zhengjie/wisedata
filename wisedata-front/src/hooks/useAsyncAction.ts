import { useCallback, useState } from 'react'
import { runAction, type RunActionOptions } from '../utils/asyncAction'

export function useAsyncAction() {
  const [keys, setKeys] = useState<Set<string>>(new Set())

  const withLoading = useCallback(
    async <T,>(key: string, fn: () => Promise<T>, options?: RunActionOptions<T>) => {
      setKeys((prev) => new Set(prev).add(key))
      try {
        return await runAction(fn, options)
      } finally {
        setKeys((prev) => {
          const next = new Set(prev)
          next.delete(key)
          return next
        })
      }
    },
    [],
  )

  const isLoading = useCallback((key: string) => keys.has(key), [keys])

  return { withLoading, isLoading }
}
