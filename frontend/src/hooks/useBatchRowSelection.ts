import { useCallback, useEffect, useMemo, useState } from 'react'
import type { Key } from 'react'
import type { TableRowSelection } from 'antd/es/table/interface'

export function useBatchRowSelection<T extends object>(
  resetDeps: unknown[] = [],
  getCheckboxProps?: (record: T) => { disabled?: boolean },
) {
  const [selectedRowKeys, setSelectedRowKeys] = useState<Key[]>([])

  useEffect(() => {
    setSelectedRowKeys([])
    // eslint-disable-next-line react-hooks/exhaustive-deps -- clear when list filters change
  }, resetDeps)

  const rowSelection = useMemo<TableRowSelection<T>>(
    () => ({
      selectedRowKeys,
      onChange: (keys) => setSelectedRowKeys(keys),
      getCheckboxProps,
    }),
    [selectedRowKeys, getCheckboxProps],
  )

  const clearSelection = useCallback(() => setSelectedRowKeys([]), [])

  return { rowSelection, selectedRowKeys, clearSelection }
}