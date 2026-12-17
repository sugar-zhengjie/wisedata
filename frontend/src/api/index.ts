import { http, unwrap } from './client'
import type {
  AgentKnowledgeDoc,
  AiModelConfig,
  BizKnowledgeTerm,
  DatasourceRequest,
  DatasetColumnRequest,
  DatasetRequest,
  DsDataset,
  DsDatasetColumn,
  DsDatasource,
  DsSyncLog,
  EtlFlow,
  EtlJobRun,
  EtlNodeTemplate,
  FlowDetailResponse,
  FlowSaveRequest,
  JobDetailResponse,
  KnowledgeTermRequest,
  ModelConfigRequest,
  ModelTestResult,
  PreviewResult,
  QueryResult,
  RegisterOdsRequest,
  RegisterOdsResult,
  ImportFileResult,
  VectorDocument,
} from './types'

/** 大文件上传（知识文档、CSV 等）HTTP 超时 */
const UPLOAD_TIMEOUT_MS = 600_000

export type KnowledgeUploadProgress = (percent: number, phase: 'upload' | 'merge') => void

/** Ant Design Upload 可能传入 RcFile，真实 File 在 originFileObj */
export function resolveBrowserFile(file: File | Blob): File {
  const f = file as File & { originFileObj?: File }
  if (f instanceof File && f.size > 0) {
    return f
  }
  if (f.originFileObj instanceof File) {
    return f.originFileObj
  }
  if (file instanceof File) {
    return file
  }
  throw new Error('无法读取本地文件，请重新选择')
}

async function uploadDocChunked(
  file: File,
  agentId: string,
  onProgress?: KnowledgeUploadProgress,
): Promise<AgentKnowledgeDoc> {
  const session = await unwrap<{
    uploadId: string
    chunkSize: number
    totalChunks: number
  }>(
    http.post('/knowledge/docs/uploads', {
      filename: file.name,
      totalSize: file.size,
      agentId,
    }),
  )
  const { uploadId, chunkSize, totalChunks } = session
  for (let i = 0; i < totalChunks; i++) {
    const start = i * chunkSize
    const end = Math.min(file.size, start + chunkSize)
    const blob = file.slice(start, end)
    await http.put(`/knowledge/docs/uploads/${uploadId}/chunks/${i}`, blob, {
      headers: { 'Content-Type': 'application/octet-stream' },
      timeout: UPLOAD_TIMEOUT_MS,
    })
    onProgress?.(Math.round(((i + 1) / totalChunks) * 92), 'upload')
  }
  onProgress?.(96, 'merge')
  const doc = await unwrap<AgentKnowledgeDoc>(
    http.post(`/knowledge/docs/uploads/${uploadId}/complete`, null, {
      timeout: UPLOAD_TIMEOUT_MS,
    }),
  )
  onProgress?.(100, 'merge')
  return doc
}

// ── Datasources ──
export const datasourceApi = {
  list: () => unwrap<DsDatasource[]>(http.get('/datasources')),
  get: (id: number) => unwrap<DsDatasource>(http.get(`/datasources/${id}`)),
  save: (data: DatasourceRequest) => unwrap<DsDatasource>(http.post('/datasources', data)),
  delete: (id: number) => unwrap<void>(http.delete(`/datasources/${id}`)),
  test: (data: DatasourceRequest) => unwrap<{ success: boolean }>(http.post('/datasources/test', data)),
  testById: (id: number) => unwrap<{ success: boolean }>(http.post(`/datasources/${id}/test`)),
  tables: (id: number, schema?: string) =>
    unwrap<string[]>(http.get(`/datasources/${id}/tables`, { params: { schema } })),
}

// ── Datasets ──
export const datasetApi = {
  /** scope=warehouse 仅 ODS/DWD/DWS/DIM/ADS，不含 ETL 流程中间表 */
  list: (params?: { scope?: 'warehouse' }) =>
    unwrap<DsDataset[]>(http.get('/datasets', { params: params?.scope ? { scope: params.scope } : undefined })),
  listWarehouse: () => unwrap<DsDataset[]>(http.get('/datasets', { params: { scope: 'warehouse' } })),
  get: (id: number) => unwrap<DsDataset>(http.get(`/datasets/${id}`)),
  columns: (id: number) => unwrap<DsDatasetColumn[]>(http.get(`/datasets/${id}/columns`)),
  replaceColumns: (id: number, columns: DatasetColumnRequest[]) =>
    unwrap<DsDatasetColumn[]>(http.put(`/datasets/${id}/columns`, columns)),
  save: (data: DatasetRequest) => unwrap<DsDataset>(http.post('/datasets', data)),
  delete: (id: number, dropPhysicalTable = true) =>
    unwrap<void>(http.delete(`/datasets/${id}`, { params: { dropPhysicalTable } })),
  registerOds: (data: RegisterOdsRequest) =>
    unwrap<RegisterOdsResult>(http.post('/datasets/register-ods', data)),
  latestSyncLog: (id: number) => unwrap<DsSyncLog | null>(http.get(`/datasets/${id}/sync-logs/latest`)),
  sync: (id: number) => unwrap<DsSyncLog>(http.post(`/datasets/${id}/sync`)),
  preview: (id: number, limit = 100) =>
    unwrap<QueryResult>(http.get(`/datasets/${id}/preview`, { params: { limit } })),
  importCsv: (file: File, params: { code: string; name: string; layer?: string; remark?: string }) => {
    const form = new FormData()
    form.append('file', file)
    form.append('code', params.code)
    form.append('name', params.name)
    if (params.layer) form.append('layer', params.layer)
    if (params.remark) form.append('remark', params.remark)
    return unwrap<ImportFileResult>(http.post('/datasets/import/csv', form, { timeout: UPLOAD_TIMEOUT_MS }))
  },
  importExcel: (file: File, params: { code: string; name: string }) => {
    const form = new FormData()
    form.append('file', file)
    form.append('code', params.code)
    form.append('name', params.name)
    return unwrap<ImportFileResult>(http.post('/datasets/import/excel', form, { timeout: UPLOAD_TIMEOUT_MS }))
  },
}

// ── ETL ──
export const etlApi = {
  listFlows: () => unwrap<EtlFlow[]>(http.get('/etl/flows')),
  getFlow: (id: number) => unwrap<FlowDetailResponse>(http.get(`/etl/flows/${id}`)),
  saveFlow: (data: FlowSaveRequest) => unwrap<EtlFlow>(http.post('/etl/flows', data)),
  deleteFlow: (id: number) => unwrap<void>(http.delete(`/etl/flows/${id}`)),
  listTemplates: () => unwrap<EtlNodeTemplate[]>(http.get('/etl/templates')),
  runFlow: (id: number, triggerBy = 'ui') =>
    unwrap<EtlJobRun>(http.post(`/etl/flows/${id}/run`, null, { params: { triggerBy } })),
  previewFlow: (id: number) => unwrap<PreviewResult>(http.post(`/etl/flows/${id}/preview`)),
  previewNode: (id: number, nodeKey: string) =>
    unwrap<PreviewResult>(http.post(`/etl/flows/${id}/nodes/${nodeKey}/preview`)),
  rerunNode: (id: number, nodeKey: string) =>
    unwrap<EtlJobRun>(http.post(`/etl/flows/${id}/nodes/${nodeKey}/rerun`)),
  listJobs: (params?: { flowId?: number; page?: number; size?: number }) =>
    unwrap<EtlJobRun[]>(http.get('/etl/jobs', { params })),
  getJob: (runId: number) => unwrap<JobDetailResponse>(http.get(`/etl/jobs/${runId}`)),
  cancelJob: (runId: number) => unwrap<{ status: string }>(http.post(`/etl/jobs/${runId}/cancel`)),
  submitFlow: (id: number, triggerBy = 'ui') =>
    unwrap<EtlFlow>(http.post(`/etl/flows/${id}/submit`, null, { params: { triggerBy } })),
  draftFromAi: (body: import('./types').EtlAiDraftRequest) =>
    unwrap<import('./types').EtlAiDraftResponse>(http.post('/etl/flows/ai/draft', body)),
  chatFlow: (id: number, message: string) =>
    unwrap<import('./types').EtlAiDraftResponse>(http.post(`/etl/flows/${id}/chat`, { message })),
  listFlowChatMessages: (id: number) =>
    unwrap<import('./types').ConversationMessage[]>(http.get(`/etl/flows/${id}/chat/messages`)),
  migrateIo: (id: number) => unwrap<FlowDetailResponse>(http.post(`/etl/flows/${id}/migrate-io`)),
}

/** 建仓规划 / 清洗 DAG / 数据域与 DWS 收敛 */
export const warehouseApi = {
  plan: (message: string) =>
    unwrap<{ action?: string; confidence?: number; startDatasetId?: number; clarifyHint?: string }>(
      http.post('/warehouse/plan', { message }),
    ),
  draftCleaningFlow: (body: { message: string; name?: string; inputDatasetIds?: number[] }) =>
    unwrap<EtlFlow>(http.post('/warehouse/flows/draft-from-plan', body)),
  listDomains: () => unwrap<import('./types').DwDataDomain[]>(http.get('/warehouse/planning/domains')),
  saveDomain: (body: import('./types').DwDataDomain) =>
    unwrap<import('./types').DwDataDomain>(http.post('/warehouse/planning/domains', body)),
  deleteDomain: (id: number) => unwrap<void>(http.delete(`/warehouse/planning/domains/${id}`)),
  planningMatrix: () => unwrap<Record<string, unknown>>(http.get('/warehouse/planning/matrix')),
  dwsPlan: (body: { metricCodes: string[]; dimensionColumns?: string[]; tableCode?: string }) =>
    unwrap<Record<string, unknown>>(http.post('/warehouse/dws-convergence/plan', body)),
  dwsApply: (body: { metricCodes: string[]; dimensionColumns?: string[]; tableCode?: string; switchReadPath?: boolean }) =>
    unwrap<Record<string, unknown>>(http.post('/warehouse/dws-convergence/apply', body)),
}

export const projectApi = {
  list: () => unwrap<import('./types').PlatformProject[]>(http.get('/projects')),
}

export const authApi = {
  login: async (username: string, password: string) => {
    const data = await unwrap<import('./types').AuthLoginResult>(
      http.post('/auth/login', { username, password }),
    )
    const { setAuthToken } = await import('./client')
    setAuthToken(data.token)
    return data
  },
  me: () => unwrap<import('./types').PlatformUser>(http.get('/auth/me')),
  capabilities: () =>
    unwrap<{ role?: string; permissions?: string[]; platformAdmin?: boolean }>(http.get('/auth/capabilities')),
  logout: async () => {
    const { clearAuthToken } = await import('./client')
    clearAuthToken()
  },
}

export type GraphPayload = { nodes?: Record<string, unknown>[]; edges?: Record<string, unknown>[] }

export const graphApi = {
  odsSemantic: () => unwrap<GraphPayload>(http.get('/graphs/ods-semantic')),
  lineage: () => unwrap<GraphPayload>(http.get('/graphs/lineage')),
}

export const adminApi = {
  listUsers: () => unwrap<import('./types').PlatformUser[]>(http.get('/admin/users')),
  createUser: (body: {
    username: string
    password: string
    displayName?: string
    platformAdmin?: boolean
  }) => unwrap<import('./types').PlatformUser>(http.post('/admin/users', body)),
  listProjects: () => unwrap<import('./types').PlatformProject[]>(http.get('/admin/projects')),
  createProject: (body: { code: string; name: string; remark?: string }) =>
    unwrap<import('./types').PlatformProject>(http.post('/admin/projects', body)),
  listProjectMembers: (projectId: number) =>
    unwrap<Record<string, unknown>[]>(http.get(`/admin/projects/${projectId}/members`)),
  addProjectMember: (projectId: number, userId: number, roleCode: string) =>
    unwrap<unknown>(http.post(`/admin/projects/${projectId}/members`, { userId, roleCode })),
}

// ── Knowledge & Models ──
export const knowledgeApi = {
  listTerms: () => unwrap<BizKnowledgeTerm[]>(http.get('/knowledge/terms')),
  saveTerm: (data: KnowledgeTermRequest) => unwrap<BizKnowledgeTerm>(http.post('/knowledge/terms', data)),
  deleteTerm: (id: number) => unwrap<void>(http.delete(`/knowledge/terms/${id}`)),
  searchTerms: (q: string, topK = 5) =>
    unwrap<VectorDocument[]>(http.get('/knowledge/terms/search', { params: { q, topK } })),
  /** 异步分批将全部业务术语重新写入向量库 */
  revectorizeAllTerms: () =>
    unwrap<{ jobId: number; status: string; message: string }>(http.post('/knowledge/terms/reindex')),
  listDocs: () => unwrap<AgentKnowledgeDoc[]>(http.get('/knowledge/docs')),
  /** 知识文档一律分片上传，避免单次超大 multipart 触发 Tomcat 限制 */
  uploadDoc: async (file: File | Blob, agentId = 'etl', onProgress?: KnowledgeUploadProgress) => {
    const realFile = resolveBrowserFile(file)
    return uploadDocChunked(realFile, agentId, onProgress)
  },
  /** 重建指定数据集的表结构向量索引 */
  rebuildSchemaVectorIndex: (datasetId: number) =>
    unwrap<{ status: string }>(http.post('/knowledge/schema/reindex', null, { params: { datasetId } })),
  searchSchema: (q: string, topK = 5) =>
    unwrap<VectorDocument[]>(http.get('/knowledge/schema/search', { params: { q, topK } })),
}

export const modelApi = {
  list: () => unwrap<AiModelConfig[]>(http.get('/models')),
  save: (data: ModelConfigRequest) => unwrap<AiModelConfig>(http.post('/models', data)),
  delete: (id: number) => unwrap<void>(http.delete(`/models/${id}`)),
  test: (id: number) => unwrap<ModelTestResult>(http.post(`/models/${id}/test`)),
  projectStatus: () => unwrap<{ projectId: number; configured: boolean }>(http.get('/models/project-status')),
  bootstrapFromDefault: () => unwrap<{ projectId: number; copied: number }>(http.post('/models/bootstrap-from-default')),
}

export const biApi = {
  listCharts: () => unwrap<import('./types').BiChartCard[]>(http.get('/bi/charts')),
  refreshReport: (id: number) => unwrap<import('./types').BiChartCard>(http.post(`/bi/reports/${id}/refresh`)),
  drillReport: (id: number, column: string, value: string) =>
    unwrap<{ chart?: import('./types').ChartSpec; narrative?: string; query?: import('./types').AnalyticsQuery; success?: boolean; message?: string }>(
      http.post(`/bi/reports/${id}/drill`, { column, value }),
    ),
  scheduleReport: (id: number, cron: string, timezone = 'Asia/Shanghai') =>
    unwrap<void>(http.post(`/bi/reports/${id}/schedule`, { cron, timezone })),
  exportXlsx: (id: number) => http.get(`/bi/reports/${id}/export`, { responseType: 'blob' }),
  markVerified: (question: string, query: import('./types').AnalyticsQuery) =>
    unwrap<void>(http.post('/bi/verified', { question, query })),
  listDashboards: () => unwrap<import('./types').BiDashboard[]>(http.get('/bi/dashboards')),
  getDashboard: (id: number) => unwrap<import('./types').BiDashboard>(http.get(`/bi/dashboards/${id}`)),
  saveDashboard: (body: { title: string; reportIds: number[]; chartTypes?: string[]; cron?: string; timezone?: string; filters?: import('./types').BiDashboard['filters'] }) =>
    unwrap<import('./types').BiDashboard>(http.post('/bi/dashboards', body)),
  updateDashboard: (id: number, body: { title?: string; reportIds?: number[]; chartTypes?: string[]; cron?: string; timezone?: string; filters?: import('./types').BiDashboard['filters'] }) =>
    unwrap<import('./types').BiDashboard>(http.put(`/bi/dashboards/${id}`, body)),
  composeDashboard: (body: { prompt: string; dashboardId?: number }) =>
    unwrap<import('./types').BiDashboard>(http.post('/bi/dashboards/ai', body)),
  runDashboard: (id: number, filters?: import('./types').BiDashboard['filters']) =>
    unwrap<import('./types').BiDashboard>(http.post(`/bi/dashboards/${id}/run`, filters ?? {})),
  deleteDashboard: (id: number) => unwrap<void>(http.delete(`/bi/dashboards/${id}`)),
  listRowPolicies: (datasetId?: number) =>
    unwrap<import('./types').BiRowPolicy[]>(http.get('/bi/row-policies', { params: { datasetId } })),
  saveRowPolicy: (body: import('./types').BiRowPolicy) =>
    unwrap<import('./types').BiRowPolicy>(http.post('/bi/row-policies', body)),
  deleteRowPolicy: (id: number) => unwrap<void>(http.delete(`/bi/row-policies/${id}`)),
  listMandatoryFilters: (datasetId?: number) =>
    unwrap<import('./types').BiMandatoryFilter[]>(http.get('/bi/mandatory-filters', { params: { datasetId } })),
  saveMandatoryFilter: (body: import('./types').BiMandatoryFilter) =>
    unwrap<import('./types').BiMandatoryFilter>(http.post('/bi/mandatory-filters', body)),
  deleteMandatoryFilter: (id: number) => unwrap<void>(http.delete(`/bi/mandatory-filters/${id}`)),
}

export const conversationApi = {
  createSession: (triggerBy = 'ui') =>
    unwrap<import('./types').ConversationSession>(http.post('/conversation/sessions', null, { params: { triggerBy } })),
  listSessions: (limit = 40) =>
    unwrap<import('./types').ConversationSessionItem[]>(http.get('/conversation/sessions', { params: { limit } })),
  listMessages: (sessionKey: string) =>
    unwrap<import('./types').ConversationMessage[]>(http.get(`/conversation/sessions/${sessionKey}/messages`)),
  sendMessage: (sessionKey: string, message: string) =>
    unwrap<import('./types').AgentResponse>(http.post(`/conversation/sessions/${sessionKey}/messages`, { message })),
  getWorkflowSteps: (sessionKey: string) =>
    unwrap<import('./types').WorkflowStepsPayload>(http.get(`/conversation/sessions/${sessionKey}/workflow-steps`)),
  patchWorkflowPlan: (sessionKey: string, patch: Record<string, unknown>) =>
    unwrap<{ planDraft: import('./types').WorkflowPlanDraft }>(
      http.patch(`/conversation/sessions/${sessionKey}/workflow-plan`, patch),
    ),
  regenerateWorkflowFlow: (sessionKey: string) =>
    unwrap<{ flowId?: number; link?: string }>(
      http.post(`/conversation/sessions/${sessionKey}/workflow-plan/regenerate-flow`),
    ),
}

export const catalogApi = {
  listVolumes: () => unwrap<import('./types').CatVolume[]>(http.get('/catalog/volumes')),
  saveVolume: (data: Partial<import('./types').CatVolume>) => unwrap(http.post('/catalog/volumes', data)),
  scanVolume: (id: number) => unwrap<{ objectCount: number }>(http.post(`/catalog/volumes/${id}/scan`)),
  ingestVolume: (id: number, sessionId?: string) =>
    unwrap(http.post(`/catalog/volumes/${id}/ingest`, null, { params: { sessionId } })),
}

export const semanticApi = {
  listMetrics: (status?: string) =>
    unwrap<import('./types').SemMetric[]>(http.get('/semantic/metrics', { params: { status } })),
  saveMetric: (data: Partial<import('./types').SemMetric>) => unwrap(http.post('/semantic/metrics', data)),
  deleteMetric: (id: number) => unwrap(http.delete(`/semantic/metrics/${id}`)),
  submitMetric: (id: number) => unwrap(http.post(`/semantic/metrics/${id}/submit`)),
  listDimensions: (status?: string) =>
    unwrap<import('./types').SemDimension[]>(http.get('/semantic/dimensions', { params: { status } })),
  saveDimension: (data: Partial<import('./types').SemDimension>) => unwrap(http.post('/semantic/dimensions', data)),
  deleteDimension: (id: number) => unwrap(http.delete(`/semantic/dimensions/${id}`)),
  submitDimension: (id: number) => unwrap(http.post(`/semantic/dimensions/${id}/submit`)),
  listEntities: (status?: string) =>
    unwrap<import('./types').SemEntity[]>(http.get('/semantic/entities', { params: { status } })),
  saveEntity: (data: Partial<import('./types').SemEntity>) => unwrap(http.post('/semantic/entities', data)),
  deleteEntity: (id: number) => unwrap(http.delete(`/semantic/entities/${id}`)),
  listBindings: (datasetId?: number) =>
    unwrap<import('./types').SemBinding[]>(http.get('/semantic/bindings', { params: { datasetId } })),
  saveBinding: (data: Partial<import('./types').SemBinding>) => unwrap(http.post('/semantic/bindings', data)),
  deleteBinding: (id: number) => unwrap(http.delete(`/semantic/bindings/${id}`)),
  discoverDataset: (datasetId: number) =>
    unwrap<import('./types').SemDiscoverRun>(http.post(`/semantic/discover/dataset/${datasetId}`)),
  listDiscoverRuns: (limit = 50) =>
    unwrap<import('./types').SemDiscoverRun[]>(http.get('/semantic/discover/runs', { params: { limit } })),
  listPublishedMetrics: () => unwrap<import('./types').SemMetric[]>(http.get('/semantic/metrics/published')),
  metricDetail: (code: string) =>
    unwrap<Record<string, unknown>>(http.get(`/semantic/metrics/${encodeURIComponent(code)}/detail`)),
  sqlPreview: (code: string, query?: import('./types').AnalyticsQuery) =>
    unwrap<unknown>(http.post(`/semantic/metrics/${encodeURIComponent(code)}/sql-preview`, query ?? {})),
  materializePlan: (body: { tableCode?: string; dimensionColumns?: string[]; metricColumns?: string[] }) =>
    unwrap<Record<string, unknown>>(http.post('/semantic/metrics/materialize-plan', body)),
}

export const standardsApi = {
  listUnits: () => unwrap<import('./types').StdUnit[]>(http.get('/standards/units')),
  saveUnit: (body: import('./types').StdUnit) => unwrap(http.post('/standards/units', body)),
  listCodeSets: () => unwrap<import('./types').StdCodeSet[]>(http.get('/standards/code-sets')),
  saveCodeSet: (body: import('./types').StdCodeSet) => unwrap(http.post('/standards/code-sets', body)),
  listFields: () => unwrap<import('./types').StdField[]>(http.get('/standards/fields')),
  saveField: (body: import('./types').StdField) => unwrap(http.post('/standards/fields', body)),
}

export const governanceApi = {
  pendingApprovals: () => unwrap<import('./types').GovApproval[]>(http.get('/governance/approvals/pending')),
  decide: (id: number, approve: boolean) =>
    unwrap(http.post(`/governance/approvals/${id}/decide`, null, { params: { approve } })),
}

export const platformJobApi = {
  list: (limit = 50) => unwrap<import('./types').PlatformJob[]>(http.get('/platform/jobs', { params: { limit } })),
  get: (id: number) => unwrap<import('./types').PlatformJob>(http.get(`/platform/jobs/${id}`)),
}

export const qualityApi = {
  overview: () => unwrap<import('./types').DqOverview>(http.get('/quality/overview')),
  templates: () => unwrap<import('./types').DqTemplate[]>(http.get('/quality/templates')),
  monitors: (datasetId?: number) =>
    unwrap<import('./types').DqMonitor[]>(http.get('/quality/monitors', { params: datasetId ? { datasetId } : {} })),
  saveMonitor: (body: Partial<import('./types').DqMonitor>) =>
    unwrap<import('./types').DqMonitor>(http.post('/quality/monitors', body)),
  deleteMonitor: (id: number) => unwrap<void>(http.delete(`/quality/monitors/${id}`)),
  checks: (monitorId: number) =>
    unwrap<import('./types').DqCheckView[]>(http.get(`/quality/monitors/${monitorId}/checks`)),
  saveCheck: (monitorId: number, body: Partial<import('./types').DqCheck>) =>
    unwrap<import('./types').DqCheck>(http.post(`/quality/monitors/${monitorId}/checks`, body)),
  deleteCheck: (id: number) => unwrap<void>(http.delete(`/quality/checks/${id}`)),
  aiApply: (monitorId: number, text: string) =>
    unwrap<import('./types').DqAiApplyResult>(http.post(`/quality/monitors/${monitorId}/ai-apply`, { text })),
  subscriptions: (monitorId: number) =>
    unwrap<import('./types').DqAlertSubscription[]>(http.get(`/quality/monitors/${monitorId}/subscriptions`)),
  saveSubscription: (monitorId: number, body: Partial<import('./types').DqAlertSubscription>) =>
    unwrap<import('./types').DqAlertSubscription>(http.post(`/quality/monitors/${monitorId}/subscriptions`, body)),
  deleteSubscription: (id: number) => unwrap<void>(http.delete(`/quality/subscriptions/${id}`)),
  run: (monitorId: number) =>
    unwrap<import('./types').DqCheckRun[]>(http.post(`/quality/monitors/${monitorId}/run`)),
}

export const pillarsApi = {
  listDqRules: () => unwrap<Record<string, unknown>[]>(http.get('/quality/rules')),
  saveDqRule: (body: Record<string, unknown>) => unwrap(http.post('/quality/rules', body)),
  runDqRule: (id: number) => unwrap<Record<string, unknown>>(http.post(`/quality/rules/${id}/run`)),
  unityOntology: () => unwrap<Record<string, unknown>>(http.get('/unity/ontology')),
  nl2sql: (query: string) => unwrap<Record<string, unknown>>(http.post('/unity/nl2sql', { query })),
  nl2sqlAccuracy: () => unwrap<Record<string, number>>(http.get('/unity/accuracy-estimate')),
  tcCatalogOverview: () => unwrap<Record<string, number>>(http.get('/tc-catalog/overview')),
  tcLineageGraph: () => unwrap<Record<string, unknown>>(http.get('/tc-catalog/lineage/graph')),
  owaspMatrix: () => unwrap<Record<string, unknown>[]>(http.get('/security/owasp-llm')),
  pendingConfirmations: () => unwrap<Record<string, unknown>[]>(http.get('/security/confirmations/pending')),
  decideConfirmation: (id: number, approve: boolean) =>
    unwrap(http.post(`/security/confirmations/${id}/decide`, null, { params: { approve } })),
}

export const harnessApi = {
  evalSummary: (limit = 100) => unwrap<Record<string, unknown>>(http.get('/harness/eval/summary', { params: { limit } })),
  runGoldenEval: () => unwrap<Record<string, unknown>>(http.post('/harness/eval/golden/run')),
  supplyChain: () => unwrap<Record<string, string>>(http.get('/harness/security/supply-chain')),
  listSkills: (lineOfBusiness?: string) =>
    unwrap(http.get('/harness/skills', { params: { lineOfBusiness } })),
  listSops: () => unwrap(http.get('/harness/knowledge/sops')),
}
