export interface ApiResponse<T> {
  code: number
  message: string
  data: T
}

export interface DsDatasource {
  id?: number
  name: string
  type: string
  jdbcUrl: string
  username: string
  passwordCipher?: string
  remark?: string
  enabled?: boolean
  createdAt?: string
  updatedAt?: string
}

export interface DatasourceRequest {
  id?: number
  name: string
  type: string
  jdbcUrl: string
  username: string
  password?: string
  remark?: string
  enabled?: boolean
}

export interface DsDataset {
  id?: number
  code: string
  name: string
  layer?: string
  datasourceId?: number
  sourceRef?: string
  storageType?: string
  storageRef?: string
  schemaJson?: string
  rowCount?: number
  remark?: string
  createdAt?: string
  updatedAt?: string
}

export interface DsDatasetColumn {
  id?: number
  datasetId?: number
  columnName: string
  columnAlias?: string
  columnType: string
  nullableFlag?: boolean
  columnComment?: string
  ordinalPos?: number
}

export interface DatasetColumnRequest {
  columnName: string
  columnAlias?: string
  columnType: string
  nullableFlag?: boolean
  columnComment?: string
  ordinalPos?: number
}

export interface DatasetRequest {
  id?: number
  code: string
  name: string
  layer?: string
  datasourceId?: number
  sourceRef?: string
  storageType?: string
  storageRef?: string
  remark?: string
  columns?: DatasetColumnRequest[]
}

export interface RegisterOdsRequest {
  datasourceId: number
  sourceTable: string
  code: string
  name: string
  remark?: string
}

export interface DsSyncLog {
  id?: number
  datasetId?: number
  triggerType?: string
  status?: string
  rowsSynced?: number
  errorMsg?: string
  startedAt?: string
  finishedAt?: string
}

export interface ColumnSchema {
  name: string
  type?: string
  nullable?: boolean
  comment?: string
}

export interface QueryResult {
  columns: ColumnSchema[]
  rows: Record<string, unknown>[]
  totalRows?: number
}

export interface BizKnowledgeTerm {
  id?: number
  term: string
  definition: string
  synonyms?: string
  datasetId?: number
  columnName?: string
  tableName?: string
  agentId?: string
  enabled?: boolean
  createdAt?: string
  updatedAt?: string
}

export interface KnowledgeTermRequest {
  id?: number
  term: string
  definition: string
  synonyms?: string
  datasetId?: number
  columnName?: string
  tableName?: string
  agentId?: string
  enabled?: boolean
}

export interface AgentKnowledgeDoc {
  id?: number
  filename: string
  storagePath?: string
  agentId?: string
  status?: string
  chunkCount?: number
  createdAt?: string
  updatedAt?: string
}

export interface AiModelConfig {
  id?: number
  name: string
  modelType: string
  provider: string
  baseUrl?: string
  apiKeyCipher?: string
  modelName: string
  extraParams?: string
  isDefault?: boolean
  enabled?: boolean
  createdAt?: string
  updatedAt?: string
}

export interface ModelConfigRequest {
  id?: number
  name: string
  modelType: string
  provider: string
  baseUrl?: string
  apiKey?: string
  modelName: string
  extraParams?: Record<string, unknown>
  isDefault?: boolean
  enabled?: boolean
}

export interface VectorDocument {
  id?: string
  text: string
  metadata?: Record<string, unknown>
}

export interface EtlFlow {
  id?: number
  name: string
  version?: number
  outputDatasetId?: number
  description?: string
  enabled?: boolean
  createdAt?: string
  updatedAt?: string
}

export interface EtlFlowNode {
  id?: number
  flowId?: number
  nodeKey: string
  nodeName: string
  nodeType?: string
  positionX?: number
  positionY?: number
  inputDatasetRefs?: string
  prompt?: string
  templateId?: number
}

export interface EtlFlowEdge {
  id?: number
  flowId?: number
  fromNodeKey: string
  toNodeKey: string
}

export interface EtlNodeTemplate {
  id?: number
  name: string
  transformType: string
  fixedPromptTemplate?: string
  enabled?: boolean
}

export interface FlowNodeRequest {
  id?: number
  nodeKey: string
  nodeName: string
  nodeType?: string
  positionX?: number
  positionY?: number
  inputDatasetRefs?: string
  prompt?: string
  templateId?: number
}

export interface FlowEdgeRequest {
  fromNodeKey: string
  toNodeKey: string
}

export interface FlowSaveRequest {
  id?: number
  name: string
  description?: string
  outputDatasetId?: number
  nodes?: FlowNodeRequest[]
  edges?: FlowEdgeRequest[]
}

export interface FlowDetailResponse {
  id?: number
  name: string
  description?: string
  outputDatasetId?: number
  nodes: EtlFlowNode[]
  edges: EtlFlowEdge[]
}

export interface EtlJobRun {
  id?: number
  flowId?: number
  runMode?: string
  status?: string
  triggerBy?: string
  errorMsg?: string
  startedAt?: string
  finishedAt?: string
  createdAt?: string
}

export interface EtlNodeRun {
  id?: number
  jobRunId?: number
  nodeId?: number
  nodeKey?: string
  status?: string
  inputSchema?: string
  outputSchema?: string
  normalizedQuery?: string
  rowCount?: number
  errorLog?: string
  startedAt?: string
  finishedAt?: string
}

export interface JobDetailResponse {
  jobRun: EtlJobRun
  nodeRuns: EtlNodeRun[]
}

export interface NodePreview {
  nodeKey: string
  nodeName?: string
  columns: string[]
  sample: Record<string, unknown>[]
  rowCount?: number
  status?: string
}

export interface PreviewResult {
  jobRunId: number
  chain: NodePreview[]
}
