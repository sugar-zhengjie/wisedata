/** 与后端 EtlNodeType 枚举一致 */
export type EtlNodeTypeCode =
  | 'INPUT'
  | 'OUTPUT'
  | 'SELECT_COLUMNS'
  | 'FILTER_ROWS'
  | 'DEDUPLICATE'
  | 'GROUP_AGGREGATE'
  | 'JOIN'
  | 'FILL_NULL'
  | 'REPLACE_VALUES'
  | 'ADD_COLUMN'
  | 'MERGE_COLUMNS'
  | 'UNION_ROWS'
  | 'ROW_TO_COLUMN'
  | 'COLUMN_TO_ROW'
  | 'SORT_ROWS'
  | 'MATRIX_TRANSPOSE'

export interface EtlNodeTypeMeta {
  value: EtlNodeTypeCode
  label: string
  short: string
  description: string
  defaultNodeName: string
  color: string
  group: 'input' | 'transform' | 'output'
  /** 节点 Prompt 占位说明 */
  promptPlaceholder?: string
}

export const ETL_NODE_TYPES: EtlNodeTypeMeta[] = [
  {
    value: 'INPUT',
    label: '数据输入',
    short: '输入',
    description: '绑定项目数据集作为流程入口',
    defaultNodeName: '数据输入',
    color: '#52c41a',
    group: 'input',
  },
  {
    value: 'SELECT_COLUMNS',
    label: '选择列',
    short: '选列',
    description: '保留需要的字段，去掉多余列',
    defaultNodeName: '选择列',
    color: '#597ef7',
    group: 'transform',
    promptPlaceholder: '例如：只保留 order_id、amount、region',
  },
  {
    value: 'FILTER_ROWS',
    label: '筛选行',
    short: '筛选',
    description: '按条件过滤记录',
    defaultNodeName: '筛选行',
    color: '#1677ff',
    group: 'transform',
    promptPlaceholder: '例如：region=华东 且 amount>100',
  },
  {
    value: 'DEDUPLICATE',
    label: '去重',
    short: '去重',
    description: '按主键或业务键去重',
    defaultNodeName: '去重',
    color: '#13c2c2',
    group: 'transform',
    promptPlaceholder: '例如：按 order_id 去重，保留最新一条',
  },
  {
    value: 'GROUP_AGGREGATE',
    label: '分组聚合',
    short: '聚合',
    description: '分组汇总指标（DWS/指标常用）',
    defaultNodeName: '分组聚合',
    color: '#9254de',
    group: 'transform',
    promptPlaceholder: '例如：按地区汇总销售额 sum(amount)',
  },
  {
    value: 'JOIN',
    label: '关联',
    short: '关联',
    description: '与另一上游数据集做 join',
    defaultNodeName: '关联',
    color: '#fa541c',
    group: 'transform',
    promptPlaceholder: '例如：左关联维度表，键 customer_id',
  },
  {
    value: 'FILL_NULL',
    label: '空值填充',
    short: '填空',
    description: '为空字段填默认值',
    defaultNodeName: '空值填充',
    color: '#faad14',
    group: 'transform',
    promptPlaceholder: '例如：status 为空时填 unknown',
  },
  {
    value: 'REPLACE_VALUES',
    label: '值替换',
    short: '替换',
    description: '批量替换列取值',
    defaultNodeName: '值替换',
    color: '#eb2f96',
    group: 'transform',
    promptPlaceholder: '例如：将 M/F 替换为 男/女',
  },
  {
    value: 'ADD_COLUMN',
    label: '计算列',
    short: '计算列',
    description: '新增派生字段',
    defaultNodeName: '计算列',
    color: '#722ed1',
    group: 'transform',
    promptPlaceholder: '例如：amount_with_tax = amount * 1.13',
  },
  {
    value: 'MERGE_COLUMNS',
    label: '合并列',
    short: '并列',
    description: '多列合并为一个字段',
    defaultNodeName: '合并列',
    color: '#2f54eb',
    group: 'transform',
    promptPlaceholder: '例如：将 first_name 与 last_name 合并为 full_name',
  },
  {
    value: 'UNION_ROWS',
    label: '行合并',
    short: 'Union',
    description: '纵向拼接多张表',
    defaultNodeName: '行合并',
    color: '#389e0d',
    group: 'transform',
    promptPlaceholder: '例如：合并本月与上月明细，列对齐',
  },
  {
    value: 'ROW_TO_COLUMN',
    label: '行转列',
    short: '透视',
    description: '透视列取值展开为宽表新列',
    defaultNodeName: '行转列',
    color: '#531dab',
    group: 'transform',
    promptPlaceholder: '例如：按 region 保留，month 展开为列，汇总 amount',
  },
  {
    value: 'COLUMN_TO_ROW',
    label: '列转行',
    short: '熔化',
    description: '多列熔化为属性名 + 属性值',
    defaultNodeName: '列转行',
    color: '#08979c',
    group: 'transform',
    promptPlaceholder: '例如：jan/feb 列熔化为 month 与 value',
  },
  {
    value: 'SORT_ROWS',
    label: '排序',
    short: '排序',
    description: '按一个或多个字段排序',
    defaultNodeName: '排序',
    color: '#096dd9',
    group: 'transform',
    promptPlaceholder: '例如：按 amount 降序，再按 region 升序',
  },
  {
    value: 'MATRIX_TRANSPOSE',
    label: '矩阵转置',
    short: '转置',
    description: '行列互换（原字段名为行）',
    defaultNodeName: '矩阵转置',
    color: '#ad4e00',
    group: 'transform',
    promptPlaceholder: '例如：用 id 列作为转置后动态列标题',
  },
  {
    value: 'OUTPUT',
    label: '输出登记',
    short: '输出',
    description: '声明目标分层与数据集编码并入仓',
    defaultNodeName: '输出登记',
    color: '#fa8c16',
    group: 'output',
  },
]

const BY_CODE = Object.fromEntries(ETL_NODE_TYPES.map((m) => [m.value, m])) as Record<
  EtlNodeTypeCode,
  EtlNodeTypeMeta
>

const LEGACY_MAP: Record<string, EtlNodeTypeCode> = {
  NORMALIZE: 'FILTER_ROWS',
  CLEAN: 'FILTER_ROWS',
  PASS: 'DEDUPLICATE',
}

export function etlNodeMeta(code?: string | null): EtlNodeTypeMeta {
  const raw = (code ?? 'FILTER_ROWS').toUpperCase()
  const key = (LEGACY_MAP[raw] ?? raw) as EtlNodeTypeCode
  return BY_CODE[key] ?? BY_CODE.FILTER_ROWS
}

export function etlNodeTypeLabel(code?: string | null): string {
  return etlNodeMeta(code).label
}

export function etlNodeSelectOptions() {
  return ETL_NODE_TYPES.map((m) => ({
    value: m.value,
    label: m.label,
  }))
}

export const ETL_NODE_GROUPS: { key: string; title: string; types: EtlNodeTypeCode[] }[] = [
  { key: 'input', title: '输入', types: ['INPUT'] },
  {
    key: 'transform',
    title: '清洗 / 加工',
    types: [
      'SELECT_COLUMNS',
      'FILTER_ROWS',
      'DEDUPLICATE',
      'GROUP_AGGREGATE',
      'JOIN',
      'FILL_NULL',
      'REPLACE_VALUES',
      'ADD_COLUMN',
      'MERGE_COLUMNS',
      'UNION_ROWS',
      'ROW_TO_COLUMN',
      'COLUMN_TO_ROW',
      'SORT_ROWS',
      'MATRIX_TRANSPOSE',
    ],
  },
  { key: 'output', title: '输出', types: ['OUTPUT'] },
]