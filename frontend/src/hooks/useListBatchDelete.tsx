import { useCallback } from 'react'
import ListBatchDelete from '../components/ListBatchDelete'
import { batchDeleteIds, reportBatchDeleteResult } from '../utils/batchDelete'
import { useAsyncAction } from './useAsyncAction'
import { useBatchRowSelection } from './useBatchRowSelection'

type Options<T extends object> = {
  onDeleteOne: (id: number) => Promise<unknown>
  /** 若提供则批量删除走单次请求，否则并行多次 onDeleteOne */
  onDeleteBatch?: (ids: number[]) => Promise<unknown>
  onAfter?: () => void | Promise<void>
  resetDeps?: unknown[]
  getCheckboxProps?: (record: T) => { disabled?: boolean }
  label?: string
  title?: string
  description?: string | ((count: number) => string)
}

export function useListBatchDelete<T extends object>(options: Options<T>) {
  const {
    onDeleteOne,
    onDeleteBatch,
    onAfter,
    resetDeps = [],
    getCheckboxProps,
    label,
    title,
    description,
  } = options
  const { withLoading, isLoading } = useAsyncAction()
  const { rowSelection, selectedRowKeys, clearSelection } = useBatchRowSelection<T>(
    resetDeps,
    getCheckboxProps,
  )

  const confirmBatchDelete = useCallback(() => {
    void withLoading('batch-delete', async () => {
      const ids = selectedRowKeys.map((k) => Number(k))
      let ok = 0
      let fail = 0
      if (onDeleteBatch) {
        try {
          await onDeleteBatch(ids)
          ok = ids.length
        } catch {
          fail = ids.length
        }
      } else {
        const result = await batchDeleteIds(selectedRowKeys, onDeleteOne)
        ok = result.ok
        fail = result.fail
      }
      clearSelection()
      await onAfter?.()
      reportBatchDeleteResult(ok, fail)
    })
  }, [selectedRowKeys, onDeleteOne, onDeleteBatch, onAfter, clearSelection, withLoading])

  const desc =
    typeof description === 'function' ? description(selectedRowKeys.length) : description

  const batchDeleteToolbar = (
    <ListBatchDelete
      count={selectedRowKeys.length}
      loading={isLoading('batch-delete')}
      label={label}
      title={title}
      description={desc}
      onConfirm={confirmBatchDelete}
    />
  )

  return { rowSelection, batchDeleteToolbar, selectedRowKeys, clearSelection }
}