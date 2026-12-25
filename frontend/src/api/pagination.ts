import type { TablePaginationConfig } from 'antd/es/table'

export interface PageResult<T> {
  total: number
  page: number
  size: number
  records: T[]
}

export type PageParams = {
  page?: number
  size?: number
  /** 列表关键词（后端 LIKE 检索） */
  keyword?: string
}

export const DEFAULT_PAGE = 1
export const DEFAULT_PAGE_SIZE = 20

export function pageQueryParams(page?: number, size?: number): { page: number; size: number } {
  return {
    page: page && page > 0 ? page : DEFAULT_PAGE,
    size: size && size > 0 ? size : DEFAULT_PAGE_SIZE,
  }
}

/** 分页 + keyword / layer / status 等查询参数（空值自动省略） */
export function pageSearchParams(
  params?: PageParams & Record<string, string | number | undefined | null>,
): Record<string, string | number> {
  const out: Record<string, string | number> = { ...pageQueryParams(params?.page, params?.size) }
  if (!params) {
    return out
  }
  for (const [key, val] of Object.entries(params)) {
    if (key === 'page' || key === 'size') {
      continue
    }
    if (val === undefined || val === null || val === '') {
      continue
    }
    out[key] = val
  }
  return out
}

/** 下拉/图编排等需要全量时：按页拉取直到取完 */
export async function fetchAllRecords<T>(
  fetchPage: (page: number, size: number) => Promise<PageResult<T>>,
  pageSize = 200,
): Promise<T[]> {
  const first = await fetchPage(1, pageSize)
  const all = [...first.records]
  const totalPages = Math.ceil(first.total / first.size)
  for (let p = 2; p <= totalPages; p++) {
    const next = await fetchPage(p, pageSize)
    all.push(...next.records)
  }
  return all
}

export function tablePagination(
  total: number,
  page: number,
  pageSize: number,
  onChange: (page: number, size: number) => void,
): TablePaginationConfig {
  return {
    current: page,
    pageSize,
    total,
    showSizeChanger: true,
    pageSizeOptions: ['10', '20', '50', '100'],
    showTotal: (t) => `共 ${t} 条`,
    onChange: (p, ps) => onChange(p, ps || pageSize),
  }
}