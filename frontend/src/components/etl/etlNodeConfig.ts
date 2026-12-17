import type { EtlNodeTypeCode } from './etlNodeMeta'

/** 结构化与补充说明如何参与执行 */
export type NodeExecutionMode = 'MERGED' | 'STRUCTURED' | 'PROMPT'

export type FilterMatch = 'ALL' | 'ANY'

export interface FilterCondition {
  column: string
  operator: string
  value: string
}

export interface FilterNodeConfig {
  match: FilterMatch
  conditions: FilterCondition[]
}

export type JoinType = 'LEFT' | 'INNER' | 'RIGHT' | 'FULL'

export interface JoinNodeConfig {
  joinType: JoinType
  leftInputKey: string
  rightInputKey: string
  leftKeyColumn: string
  rightKeyColumn: string
}

export interface SelectColumnsNodeConfig {
  mode: 'keep' | 'drop'
  columns: string[]
}

export interface DeduplicateNodeConfig {
  columns: string[]
  keep: 'FIRST' | 'LAST'
}

export interface AggregateRule {
  column: string
  fn: string
  alias?: string
}

export interface GroupAggregateNodeConfig {
  groupBy: string[]
  aggregates: AggregateRule[]
}

export interface RowToColumnNodeConfig {
  rowKeys: string[]
  pivotColumn: string
  valueColumn: string
  aggFunc: string
}

export interface ColumnToRowNodeConfig {
  idColumns: string[]
  valueColumns: string[]
  attributeColumn: string
  valueColumn: string
}

export interface SortOrderRule {
  column: string
  direction: 'ASC' | 'DESC'
}

export interface SortRowsNodeConfig {
  orders: SortOrderRule[]
}

export interface MatrixTransposeNodeConfig {
  headerColumn?: string
}

export interface FillNullRule {
  column: string
  value: string
}

export interface ReplaceValueRule {
  column: string
  from: string
  to: string
}

export type EtlNodeConfig =
  | FilterNodeConfig
  | JoinNodeConfig
  | SelectColumnsNodeConfig
  | DeduplicateNodeConfig
  | GroupAggregateNodeConfig
  | { rules: FillNullRule[] }
  | { rules: ReplaceValueRule[] }

export const FILTER_OPERATORS = [
  { value: '=', label: '等于' },
  { value: '!=', label: '不等于' },
  { value: '>', label: '大于' },
  { value: '>=', label: '大于等于' },
  { value: '<', label: '小于' },
  { value: '<=', label: '小于等于' },
  { value: 'contains', label: '包含' },
  { value: 'is_null', label: '为空' },
  { value: 'is_not_null', label: '不为空' },
]

export const AGG_FUNCTIONS = ['sum', 'count', 'avg', 'min', 'max']

export const EXECUTION_MODE_OPTIONS: { value: NodeExecutionMode; label: string; hint: string }[] = [
  {
    value: 'MERGED',
    label: '结构化 + 补充说明（推荐）',
    hint: '两者都生效；若冲突，以结构化规则为准',
  },
  {
    value: 'STRUCTURED',
    label: '仅结构化规则',
    hint: '忽略补充说明，完全按表单配置执行',
  },
  {
    value: 'PROMPT',
    label: '仅补充说明',
    hint: '忽略结构化表单，按自然语言执行（旧模式）',
  },
]

export function defaultNodeConfig(nodeType?: string): Record<string, unknown> {
  const t = (nodeType ?? 'FILTER_ROWS').toUpperCase()
  const base = { executionMode: 'MERGED' as NodeExecutionMode }
  switch (t) {
    case 'FILTER_ROWS':
      return { ...base, match: 'ALL', conditions: [{ column: '', operator: '=', value: '' }] }
    case 'JOIN':
      return {
        ...base,
        joinType: 'LEFT',
        leftInputKey: '',
        rightInputKey: '',
        leftKeyColumn: '',
        rightKeyColumn: '',
      }
    case 'SELECT_COLUMNS':
      return { ...base, mode: 'keep', columns: [''] }
    case 'DEDUPLICATE':
      return { ...base, columns: [''], keep: 'FIRST' }
    case 'GROUP_AGGREGATE':
      return { ...base, groupBy: [''], aggregates: [{ column: '', fn: 'sum', alias: '' }] }
    case 'FILL_NULL':
      return { ...base, rules: [{ column: '', value: '' }] }
    case 'REPLACE_VALUES':
      return { ...base, rules: [{ column: '', from: '', to: '' }] }
    case 'ROW_TO_COLUMN':
      return {
        ...base,
        executionMode: 'STRUCTURED' as NodeExecutionMode,
        rowKeys: [''],
        pivotColumn: '',
        valueColumn: '',
        aggFunc: 'SUM',
      }
    case 'COLUMN_TO_ROW':
      return {
        ...base,
        executionMode: 'STRUCTURED' as NodeExecutionMode,
        idColumns: [''],
        valueColumns: [''],
        attributeColumn: 'attribute',
        valueColumn: 'value',
      }
    case 'SORT_ROWS':
      return {
        ...base,
        executionMode: 'STRUCTURED' as NodeExecutionMode,
        orders: [{ column: '', direction: 'ASC' }],
      }
    case 'MATRIX_TRANSPOSE':
      return { ...base, executionMode: 'STRUCTURED' as NodeExecutionMode, headerColumn: '' }
    default:
      return base
  }
}

export function parseNodeConfigJson(raw?: string | null, nodeType?: string): Record<string, unknown> {
  if (!raw?.trim()) {
    return defaultNodeConfig(nodeType)
  }
  try {
    const parsed = JSON.parse(raw) as Record<string, unknown>
    return { ...defaultNodeConfig(nodeType), ...parsed }
  } catch {
    return defaultNodeConfig(nodeType)
  }
}

export function stringifyNodeConfig(cfg: Record<string, unknown>): string {
  return JSON.stringify(cfg)
}

export function supportsStructuredConfig(nodeType?: string): boolean {
  const t = (nodeType ?? '').toUpperCase()
  return (
    [
      'FILTER_ROWS',
      'JOIN',
      'SELECT_COLUMNS',
      'DEDUPLICATE',
      'GROUP_AGGREGATE',
      'FILL_NULL',
      'REPLACE_VALUES',
      'ROW_TO_COLUMN',
      'COLUMN_TO_ROW',
      'SORT_ROWS',
      'MATRIX_TRANSPOSE',
    ] as EtlNodeTypeCode[]
  ).includes(t as EtlNodeTypeCode)
}