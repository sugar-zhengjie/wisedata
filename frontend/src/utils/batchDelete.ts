import { message } from 'antd'
import type { Key } from 'react'

export async function batchDeleteIds(
  ids: Key[],
  deleteOne: (id: number) => Promise<unknown>,
): Promise<{ ok: number; fail: number }> {
  const results = await Promise.allSettled(ids.map((k) => deleteOne(Number(k))))
  let ok = 0
  let fail = 0
  for (const r of results) {
    if (r.status === 'fulfilled') ok++
    else fail++
  }
  return { ok, fail }
}

export function reportBatchDeleteResult(ok: number, fail: number) {
  if (fail > 0) {
    message.warning(`已删除 ${ok} 条，${fail} 条失败`)
  } else if (ok > 0) {
    message.success(`已删除 ${ok} 条`)
  }
}