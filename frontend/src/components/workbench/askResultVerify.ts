import type { ChartSpec } from '../../api/types'

export type AskVerifyHint = {
  level: 'info' | 'warning'
  title: string
  bullets: string[]
}

function isZeroish(v: unknown): boolean {
  if (v == null || v === '') return true
  const n = Number(v)
  return !Number.isNaN(n) && n === 0
}

function looksLikeCountColumn(name: string): boolean {
  const k = name.toLowerCase()
  return k.includes('cnt') || k.includes('count') || k.includes('人数') || k.includes('subject')
}

/** 结果是否「看起来像数字答案」但全部为 0（需人工核对，不能仅靠解读文案） */
export function isSuspiciousZeroResult(chart?: ChartSpec): boolean {
  const rows = chart?.data
  if (!rows?.length) return false
  if (rows.length > 3) return false
  const keys = Object.keys(rows[0] ?? {})
  const measureKeys = keys.filter(looksLikeCountColumn)
  if (measureKeys.length === 0) return false
  return rows.every((row) => measureKeys.every((k) => isZeroish(row[k])))
}

export function buildAskVerifyHint(chart?: ChartSpec, sql?: string): AskVerifyHint {
  const zero = isSuspiciousZeroResult(chart)
  const bullets = [
    '展开上方「编译 SQL」，复制到数仓客户端或 BI 报表页重跑，看是否与表格一致。',
    '在「数据集」或问数里对关键列做画像（空值率、distinct 取值），确认等级、日期、标志位格式。',
    '复杂题（多表、时间窗）建议拆成两个数：先数满足条件的受试者，再数交集；两数都合理再信合计。',
  ]
  if (!sql?.trim()) {
    bullets.unshift('当前未带出 SQL：点「问数可信」若无 SQL，说明可能只走了澄清/规划，需「直接问数」或等执行完成。')
  }
  if (zero) {
    return {
      level: 'warning',
      title: '结果为 0，请先核对口径再采信解读',
      bullets: [
        '0 可能是真值（确实无人满足条件），也可能是 JOIN/类型/日期边界导致漏数。',
        ...bullets,
        '若与演示清单（QUESTIONS.md）预期不符，优先查：ae_grade 是否数值、flag 是否大小写 Y、dose_date 是否落在 ae 起止日内。',
      ],
    }
  }
  return {
    level: 'info',
    title: 'AI 解读与数字请以 SQL + 表格为准',
    bullets,
  }
}