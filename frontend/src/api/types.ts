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

export interface RegisterOdsResult {
  dataset: DsDataset
  fullSyncLog: DsSyncLog
}

export interface ImportFileResult {
  dataset: DsDataset
  fullImportLog: DsSyncLog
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
  projectId?: number
  name: string
  modelType: string
  provider: string
  baseUrl?: string
  apiKey?: string
  modelName: string
  extraParams?: string
  isDefault?: boolean
  enabled?: boolean
  createdAt?: string
  updatedAt?: string
}

export interface ModelTestResult {
  modelType: string
  message: string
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
  status?: string
  outputDatasetId?: number
  description?: string
  /** 非空表示由问数 Workflow 规划器生成的草案，不等于独立的数据清洗设计 */
  sourceSessionKey?: string
  enabled?: boolean
  createdAt?: string
  updatedAt?: string
}

/** 数据清洗流程 vs 问数会话衍生的 ETL 草案 */
export type EtlFlowOrigin = 'cleaning' | 'workflow_spawn'

export function resolveEtlFlowOrigin(flow: EtlFlow): EtlFlowOrigin {
  if (flow.sourceSessionKey) return 'workflow_spawn'
  if (flow.name?.startsWith('问数建仓')) return 'workflow_spawn'
  return 'cleaning'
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
  nodeConfigJson?: string
  templateId?: number
  targetLayer?: string
  outputDatasetCode?: string
  outputDatasetId?: number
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
  nodeConfigJson?: string
  templateId?: number
  targetLayer?: string
  outputDatasetCode?: string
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
  status?: string
  outputDatasetId?: number
  nodes: EtlFlowNode[]
  edges: EtlFlowEdge[]
}

export interface EtlAiDraftRequest {
  message: string
  name?: string
  datasetIds?: number[]
  flowId?: number
}

export interface EtlAiDraftResponse {
  flow: EtlFlow
  conversationSessionKey?: string
  warnings?: string[]
  clarifyHint?: string
  draftGraph?: FlowSaveRequest
}

export interface PlatformUser {
  id?: number
  username: string
  displayName?: string
  platformAdmin?: boolean
  enabled?: boolean
  authenticated?: boolean
}

export interface AuthLoginResult {
  token: string
  user: PlatformUser
}

export interface PlatformProject {
  id: number
  code: string
  name: string
  remark?: string
  enabled?: boolean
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
  runLog?: string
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
  columns: ColumnSchema[]
  sample: Record<string, unknown>[]
  rowCount?: number
  status?: string
  runLog?: string
  errorLog?: string
}

export interface PreviewResult {
  jobRunId?: number
  /** 未重跑 ETL，直接读上次预览数仓 */
  cached?: boolean
  jobStatus?: string
  jobErrorMsg?: string
  chain: NodePreview[]
}

export interface ConversationSession {
  id?: number
  sessionKey: string
  triggerBy?: string
}

export interface ConversationSessionItem {
  sessionKey: string
  title: string
  updatedAt?: string
  messageCount: number
}

export interface ConversationMessage {
  id?: number
  role?: string
  content?: string
  agentType?: string
  eventsJson?: string
  createdAt?: string
}

export interface ConversationEvent {
  type: string
  payload?: Record<string, unknown>
}

export interface PlatformJobRef {
  platformJobId?: number
  jobType?: string
  refType?: string
  refId?: number
  status?: string
}

export interface ChartSpec {
  chartType?: string
  title?: string
  xField?: string[]
  yField?: string[]
  seriesField?: string
  sort?: string
  data?: Record<string, unknown>[]
}

export interface AnalyticsQuery {
  metricId?: number
  metricCode?: string
  metricName?: string
  datasetId?: number
  dimensions?: string[]
  filters?: { column?: string; op?: string; value?: string }[]
  timeColumn?: string
  timeGrain?: string
  timeStart?: string
  timeEnd?: string
  comparison?: string
  chartType?: string
  question?: string
  limit?: number
}

export interface BiChartCard {
  id: string
  reportId?: number
  sessionKey?: string
  question?: string
  title?: string
  chartType?: string
  source?: 'chart_spec' | 'dataset_preview' | 'question_aggregate'
  createdAt?: string
  chart?: ChartSpec
  narrative?: string
  query?: AnalyticsQuery
  cronExpr?: string
  error?: string
}

export interface BiDashboard {
  id: number
  title: string
  itemCount?: number
  createdAt?: string
  cronExpr?: string
  timezone?: string
  filters?: {
    timeStart?: string
    timeEnd?: string
    filters?: { column?: string; op?: string; value?: string }[]
  }
  items?: BiChartCard[]
}

export interface BiRowPolicy {
  id?: number
  datasetId: number
  roleCode: string
  columnName: string
  op: string
  valueText: string
}

export interface BiMandatoryFilter {
  id?: number
  datasetId?: number
  columnName: string
  op: string
  valueText: string
  enabled?: boolean
}

export type WorkflowStepStatus =
  | 'pending'
  | 'running'
  | 'success'
  | 'failed'
  | 'skipped'
  | 'waiting_user'

export interface WorkflowStep {
  id: string
  title: string
  status: WorkflowStepStatus
  summary?: string
  meta?: Record<string, unknown>
}

export interface WorkflowPlanDraft {
  action?: string
  startDatasetId?: number
  startLayer?: string
  skipLayers?: string[]
  missingLayers?: string[]
  targetLayers?: string[]
  buildLayers?: string[] | string
  needClarify?: boolean
  clarifyHint?: string
  confidence?: number
  evidence?: string[]
  biChartType?: string
  biChartDimension?: string
  biChartMeasure?: string
  biChartSpecified?: boolean
}

export interface WorkflowTraceNode {
  id: string
  kind: string
  label: string
  status: WorkflowStepStatus
  summary?: string
  parentId?: string
  durationMs?: number
  startedAt?: string
  endedAt?: string
  meta?: Record<string, unknown>
}

export interface WorkflowStepsPayload {
  steps: WorkflowStep[]
  planDraft: WorkflowPlanDraft
  trace?: WorkflowTraceNode[]
}

export interface AgentResponse {
  replyText?: string
  agentUsed?: string
  handoffAgent?: string
  uiHints?: Record<string, unknown>
  platformJobRefs?: PlatformJobRef[]
  events?: ConversationEvent[]
}

export interface CatVolume {
  id?: number
  code: string
  name: string
  volumeType?: string
  storageUri: string
}

export interface SemMetric {
  id?: number
  code: string
  name: string
  formula?: string
  metricType?: string
  aggFn?: string
  baseMetricId?: number
  timePeriod?: string
  modifierJson?: string
  preferredGrain?: string
  unitCode?: string
  domainId?: number
  businessProcessId?: number
  description?: string
  origin?: string
  confidence?: number
  sourceDatasetId?: number
  status?: string
}

export interface DwDataDomain {
  id?: number
  code: string
  name: string
  owner?: string
  description?: string
}

export interface DwBusinessProcess {
  id?: number
  domainId?: number
  code: string
  name: string
  owner?: string
  description?: string
}

export interface StdUnit {
  id?: number
  code: string
  name: string
  scaleFactor?: number
  symbol?: string
}

export interface StdCodeSet {
  id?: number
  code: string
  name: string
  description?: string
}

export interface StdField {
  id?: number
  code: string
  name: string
  dataType?: string
  piiLevel?: string
  definition?: string
}

export interface SemDimension {
  id?: number
  code: string
  name: string
  description?: string
  origin?: string
  confidence?: number
  sourceDatasetId?: number
  status?: string
}

export interface SemEntity {
  id?: number
  code: string
  name: string
  description?: string
  origin?: string
  confidence?: number
  sourceDatasetId?: number
  status?: string
}

export interface SemBinding {
  id?: number
  logicalType: string
  logicalId: number
  datasetId?: number
  columnName?: string
  status?: string
  origin?: string
  confidence?: number
}

export interface SemDiscoverRun {
  id?: number
  sourceType?: string
  sourceId?: number
  metricsCreated?: number
  dimensionsCreated?: number
  bindingsCreated?: number
  triggeredBy?: string
  createdAt?: string
}

export interface GovApproval {
  id?: number
  targetType?: string
  targetId?: number
  status?: string
}

export interface PlatformJob {
  id?: number
  jobType?: string
  status?: string
  refType?: string
  refId?: number
  sessionId?: string
  errorMsg?: string
  startedAt?: string
  finishedAt?: string
  createdAt?: string
}

export interface DqTemplate {
  type: string
  name: string
  dimension?: string
  explanation: string
  fields: string[]
}

export interface DqMonitor {
  id?: number
  name: string
  datasetId: number
  dataScope?: string
  partitionColumn?: string
  triggerMode?: string
  flowId?: number
  enabled?: boolean
}

export interface DqCheck {
  id?: number
  monitorId?: number
  name?: string
  ruleType: string
  columnName?: string
  severity?: string
  threshold?: number
  minValue?: number
  maxValue?: number
  enumValues?: string
  maxLagHours?: number
  enabled?: boolean
}

export interface DqCheckView {
  check: DqCheck
  summary?: string
  lastStatus?: string
  lastDetail?: string
}

export interface DqAlertSubscription {
  id?: number
  monitorId?: number
  subscriberRole?: string
  channel?: string
  target: string
}

export interface DqCheckRun {
  id?: number
  checkId?: number
  status?: string
  detail?: string
  severity?: string
}

export interface DqAiApplyResult {
  applied: boolean
  message?: string
  checks?: DqCheckView[]
}

export interface DqOverview {
  updatedAt?: string
  passPercent?: number | null
  passed: number
  failed: number
  notRun: number
  dimensions: { name: string; configured: number; passed: number; failed: number; notRun: number }[]
  rules: {
    configured: number
    enabled: number
    strong: number
    weak: number
    failed: number
    strongFailed: number
    weakFailed: number
    notRun: number
  }
  monitors: {
    total: number
    enabled: number
    manual: number
    afterEtl: number
    fullScope: number
    partitionScope: number
    withoutRules: number
    withoutSubscription: number
    afterEtlMissingFlow: number
  }
  problemTables: {
    rank: number
    datasetId?: number
    tableName: string
    location: string
    monitorName: string
    failedRules: number
    strongFailed: number
    weakFailed: number
  }[]
  coverage: {
    datasets: number
    withMonitor: number
    withoutMonitor: number
    rulesNeverRun: number
    failedWithoutAlert: number
    afterEtlMissingFlow: number
  }
  gaps: {
    datasetId?: number
    tableName: string
    location: string
    gap: string
  }[]
  periods?: {
    key: string
    label: string
    countExecutions: boolean
    passPercent?: number | null
    passed: number
    failed: number
    strongFailed: number
    weakFailed: number
    notRun: number
    failedWithoutAlert: number
    dimensions: { name: string; configured: number; passed: number; failed: number; notRun: number }[]
    problemTables: DqOverview['problemTables']
    alertGaps: DqOverview['gaps']
  }[]
}
