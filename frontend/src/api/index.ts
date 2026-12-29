import { conversationLongHttpConfig, http, unwrap } from './client'
import type { PageParams, PageResult } from './pagination'
import { fetchAllRecords, pageQueryParams, pageSearchParams } from './pagination'

export type { PageParams, PageResult } from './pagination'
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
  page: (params?: PageParams) =>
    unwrap<PageResult<DsDatasource>>(http.get('/datasources', { params: pageSearchParams(params) })),
  list: () =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<DsDatasource>>(http.get('/datasources', { params: { page, size } })),
    ),
  get: (id: number) => unwrap<DsDatasource>(http.get(`/datasources/${id}`)),
  save: (data: DatasourceRequest) => unwrap<DsDatasource>(http.post('/datasources', data)),
  delete: (id: number) => unwrap<void>(http.delete(`/datasources/${id}`)),
  test: (data: DatasourceRequest) => unwrap<{ success: boolean }>(http.post('/datasources/test', data)),
  testById: (id: number) => unwrap<{ success: boolean }>(http.post(`/datasources/${id}/test`)),
  pageTables: (id: number, params?: PageParams & { schema?: string }) =>
    unwrap<PageResult<string>>(
      http.get(`/datasources/${id}/tables`, {
        params: { ...pageQueryParams(params?.page, params?.size), schema: params?.schema },
      }),
    ),
  tables: (id: number, schema?: string) =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<string>>(
        http.get(`/datasources/${id}/tables`, { params: { page, size, schema } }),
      ),
    ).then((r) => r),
}

// ── Datasets ──
export const datasetApi = {
  page: (params?: PageParams & { scope?: 'warehouse' | 'semantic'; layer?: string }) =>
    unwrap<PageResult<DsDataset>>(http.get('/datasets', { params: pageSearchParams(params) })),
  /** 下拉：数仓分层数据集全量（非表格分页） */
  listWarehouse: () => unwrap<DsDataset[]>(http.get('/datasets/options', { params: { scope: 'warehouse' } })),
  list: (params?: { scope?: 'warehouse' }) => {
    if (params?.scope === 'warehouse') {
      return datasetApi.listWarehouse()
    }
    return fetchAllRecords((page, size) => datasetApi.page({ page, size }))
  },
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
  pageFlows: (
    params?: PageParams & { status?: string; statuses?: string; origin?: 'all' | 'cleaning' | 'workflow_spawn' },
  ) => unwrap<PageResult<EtlFlow>>(http.get('/etl/flows', { params: pageSearchParams(params) })),
  listFlows: () =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<EtlFlow>>(http.get('/etl/flows', { params: { page, size } })),
    ),
  getFlow: (id: number) => unwrap<FlowDetailResponse>(http.get(`/etl/flows/${id}`)),
  saveFlow: (data: FlowSaveRequest) => unwrap<EtlFlow>(http.post('/etl/flows', data)),
  deleteFlow: (id: number) => unwrap<void>(http.delete(`/etl/flows/${id}`)),
  deleteFlowsBatch: (ids: number[]) => unwrap<void>(http.post('/etl/flows/batch-delete', { ids })),
  listTemplates: () => unwrap<EtlNodeTemplate[]>(http.get('/etl/templates')),
  runFlow: (id: number, triggerBy = 'ui') =>
    unwrap<EtlJobRun>(http.post(`/etl/flows/${id}/run`, null, { params: { triggerBy } })),
  previewFlow: (id: number) => unwrap<PreviewResult>(http.post(`/etl/flows/${id}/preview`)),
  previewNode: (id: number, nodeKey: string) =>
    unwrap<PreviewResult>(http.post(`/etl/flows/${id}/nodes/${nodeKey}/preview`)),
  rerunNode: (id: number, nodeKey: string) =>
    unwrap<EtlJobRun>(http.post(`/etl/flows/${id}/nodes/${nodeKey}/rerun`)),
  pageJobs: (params?: { flowId?: number } & PageParams) =>
    unwrap<PageResult<EtlJobRun>>(
      http.get('/etl/jobs', {
        params: {
          ...pageQueryParams(params?.page, params?.size),
          ...(params?.flowId != null ? { flowId: params.flowId } : {}),
        },
      }),
    ),
  listJobs: (params?: { flowId?: number; page?: number; size?: number }) =>
    etlApi.pageJobs(params).then((p) => p.records),
  getJob: (runId: number) => unwrap<JobDetailResponse>(http.get(`/etl/jobs/${runId}`)),
  cancelJob: (runId: number) => unwrap<{ status: string }>(http.post(`/etl/jobs/${runId}/cancel`)),
  submitFlow: (id: number, triggerBy = 'ui') =>
    unwrap<EtlFlow>(http.post(`/etl/flows/${id}/submit`, null, { params: { triggerBy }, timeout: 180_000 })),
  draftFromAi: (body: import('./types').EtlAiDraftRequest) =>
    unwrap<import('./types').EtlAiDraftResponse>(
      http.post('/etl/flows/ai/draft', body, { timeout: 300_000 }),
    ),
  chatFlow: (id: number, message: string) =>
    unwrap<import('./types').EtlAiDraftResponse>(http.post(`/etl/flows/${id}/chat`, { message })),
  listFlowChatMessages: (id: number) =>
    unwrap<import('./types').ConversationMessage[]>(http.get(`/etl/flows/${id}/chat/messages`)),
  regenerateFlow: (id: number, message?: string) =>
    unwrap<import('./types').EtlAiDraftResponse>(
      http.post(`/etl/flows/${id}/ai/regenerate`, message ? { message } : {}, { timeout: 600_000 }),
    ),
  regenerateNode: (id: number, nodeKey: string, message?: string) =>
    unwrap<import('./types').EtlAiDraftResponse>(
      http.post(`/etl/flows/${id}/nodes/${encodeURIComponent(nodeKey)}/ai/regenerate`, message ? { message } : {}),
    ),
  migrateIo: (id: number) => unwrap<FlowDetailResponse>(http.post(`/etl/flows/${id}/migrate-io`)),
  schemaLineage: (data: import('./types').FlowSaveRequest) =>
    unwrap<import('./types').EtlFlowSchemaLineageResponse>(http.post('/etl/flows/schema-lineage', data)),
  schemaLineageById: (id: number) =>
    unwrap<import('./types').EtlFlowSchemaLineageResponse>(http.get(`/etl/flows/${id}/schema-lineage`)),
}

/** 建仓规划 / 清洗 DAG / 数据域与 DWS 收敛 */
export const warehouseApi = {
  plan: (message: string) =>
    unwrap<{ action?: string; confidence?: number; startDatasetId?: number; clarifyHint?: string }>(
      http.post('/warehouse/plan', { message }),
    ),
  draftCleaningFlow: (body: { message: string; name?: string; inputDatasetIds?: number[] }) =>
    unwrap<EtlFlow>(http.post('/warehouse/flows/draft-from-plan', body)),
  odsToDwdShell: (body: { odsDatasetId: number; dwdCode?: string; domainId?: number }) =>
    unwrap<import('./types').OdsToDwdShellResult>(http.post('/warehouse/ods-to-dwd/shell', body)),
  odsToDwdShellAll: (body?: import('./types').OdsToDwdShellBatchRequest) =>
    unwrap<import('./types').OdsToDwdShellAllResult>(http.post('/warehouse/ods-to-dwd/shell-all', body ?? {})),
  ensureOdsDwdDomain: (body?: import('./types').OdsToDwdShellBatchRequest) =>
    unwrap<import('./types').DwDataDomain>(http.post('/warehouse/ods-to-dwd/ensure-domain', body ?? {})),
  pageDomains: (params?: PageParams) =>
    unwrap<PageResult<import('./types').DwDataDomain>>(
      http.get('/warehouse/planning/domains', { params: pageQueryParams(params?.page, params?.size) }),
    ),
  listDomains: () =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').DwDataDomain>>(
        http.get('/warehouse/planning/domains', { params: { page, size } }),
      ),
    ),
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
  page: (params?: PageParams) =>
    unwrap<PageResult<import('./types').PlatformProject>>(
      http.get('/projects', { params: pageQueryParams(params?.page, params?.size) }),
    ),
  list: () =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').PlatformProject>>(http.get('/projects', { params: { page, size } })),
    ),
  current: () => unwrap<import('./types').PlatformProject>(http.get('/projects/current')),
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
  menus: () => unwrap<{ menus: import('./types').AuthMenuNode[] }>(http.get('/auth/menus')),
  pageMyProjects: (params?: PageParams) =>
    unwrap<PageResult<import('./types').AuthProjectSummary>>(
      http.get('/auth/projects', { params: pageQueryParams(params?.page, params?.size) }),
    ),
  myProjects: () =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').AuthProjectSummary>>(
        http.get('/auth/projects', { params: { page, size } }),
      ),
    ),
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
  pageUsers: (params?: PageParams) =>
    unwrap<PageResult<import('./types').PlatformUser>>(
      http.get('/admin/users', { params: pageQueryParams(params?.page, params?.size) }),
    ),
  listUsers: () =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').PlatformUser>>(http.get('/admin/users', { params: { page, size } })),
    ),
  createUser: (body: {
    username: string
    password: string
    displayName?: string
    platformAdmin?: boolean
  }) => unwrap<import('./types').PlatformUser>(http.post('/admin/users', body)),
  updateUser: (
    id: number,
    body: {
      displayName?: string
      platformAdmin?: boolean
      enabled?: boolean
      password?: string
    },
  ) => unwrap<import('./types').PlatformUser>(http.put(`/admin/users/${id}`, body)),
  deleteUser: (id: number) => unwrap<void>(http.delete(`/admin/users/${id}`)),
  pageProjects: (params?: PageParams) =>
    unwrap<PageResult<import('./types').PlatformProject>>(
      http.get('/admin/projects', { params: pageQueryParams(params?.page, params?.size) }),
    ),
  listProjects: () =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').PlatformProject>>(
        http.get('/admin/projects', { params: { page, size } }),
      ),
    ),
  createProject: (body: { code: string; name: string; remark?: string }) =>
    unwrap<import('./types').PlatformProject>(http.post('/admin/projects', body)),
  updateProject: (id: number, body: { name?: string; remark?: string; enabled?: boolean; etlAutoApprove?: boolean }) =>
    unwrap<import('./types').PlatformProject>(http.put(`/admin/projects/${id}`, body)),
  pageProjectMembers: (projectId: number, params?: PageParams) =>
    unwrap<PageResult<Record<string, unknown>>>(
      http.get(`/admin/projects/${projectId}/members`, {
        params: pageQueryParams(params?.page, params?.size),
      }),
    ),
  listProjectMembers: (projectId: number) =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<Record<string, unknown>>>(
        http.get(`/admin/projects/${projectId}/members`, { params: { page, size } }),
      ),
    ),
  addProjectMember: (projectId: number, userId: number, roleCode: string) =>
    unwrap<unknown>(http.post(`/admin/projects/${projectId}/members`, { userId, roleCode })),
}

export const iamApi = {
  listPermissions: () => unwrap<string[]>(http.get('/admin/iam/permissions')),
  pageRoles: (params?: PageParams & { scope?: string }) =>
    unwrap<PageResult<import('./types').SysRole>>(
      http.get('/admin/iam/roles', {
        params: { ...pageQueryParams(params?.page, params?.size), ...(params?.scope ? { scope: params.scope } : {}) },
      }),
    ),
  listRoles: (scope?: string) =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').SysRole>>(
        http.get('/admin/iam/roles', { params: { page, size, ...(scope ? { scope } : {}) } }),
      ),
    ),
  createRole: (body: Partial<import('./types').SysRole>) =>
    unwrap<import('./types').SysRole>(http.post('/admin/iam/roles', body)),
  updateRole: (id: number, body: Partial<import('./types').SysRole>) =>
    unwrap<import('./types').SysRole>(http.put(`/admin/iam/roles/${id}`, body)),
  getRoleMenus: (id: number) => unwrap<number[]>(http.get(`/admin/iam/roles/${id}/menus`)),
  setRoleMenus: (id: number, menuIds: number[]) =>
    unwrap<void>(http.put(`/admin/iam/roles/${id}/menus`, { menuIds })),
  getRolePermissions: (id: number) => unwrap<string[]>(http.get(`/admin/iam/roles/${id}/permissions`)),
  setRolePermissions: (id: number, permissionCodes: string[]) =>
    unwrap<void>(http.put(`/admin/iam/roles/${id}/permissions`, { permissionCodes })),
  menuTree: () => unwrap<import('./types').AuthMenuNode[]>(http.get('/admin/iam/menus')),
  pageMenusFlat: (params?: PageParams) =>
    unwrap<PageResult<import('./types').SysMenu>>(
      http.get('/admin/iam/menus/flat', { params: pageQueryParams(params?.page, params?.size) }),
    ),
  listMenusFlat: () =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').SysMenu>>(
        http.get('/admin/iam/menus/flat', { params: { page, size } }),
      ),
    ),
  createMenu: (body: Partial<import('./types').SysMenu>) =>
    unwrap<import('./types').SysMenu>(http.post('/admin/iam/menus', body)),
  updateMenu: (id: number, body: Partial<import('./types').SysMenu>) =>
    unwrap<import('./types').SysMenu>(http.put(`/admin/iam/menus/${id}`, body)),
  pageAssignments: (params?: PageParams & { userId?: number; projectId?: number }) =>
    unwrap<PageResult<import('./types').IamAssignment>>(
      http.get('/admin/iam/assignments', {
        params: {
          ...pageQueryParams(params?.page, params?.size),
          ...(params?.userId != null ? { userId: params.userId } : {}),
          ...(params?.projectId != null ? { projectId: params.projectId } : {}),
        },
      }),
    ),
  listAssignments: (params?: { userId?: number; projectId?: number }) =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').IamAssignment>>(
        http.get('/admin/iam/assignments', { params: { page, size, ...params } }),
      ),
    ),
  assign: (body: { userId: number; roleId: number; projectId?: number }) =>
    unwrap<{ id: number }>(http.post('/admin/iam/assignments', body)),
  removeAssignment: (id: number) => unwrap<void>(http.delete(`/admin/iam/assignments/${id}`)),
}

// ── Knowledge & Models ──
export const knowledgeApi = {
  pageTerms: (params?: PageParams) =>
    unwrap<PageResult<BizKnowledgeTerm>>(http.get('/knowledge/terms', { params: pageSearchParams(params) })),
  listTerms: () =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<BizKnowledgeTerm>>(http.get('/knowledge/terms', { params: { page, size } })),
    ),
  saveTerm: (data: KnowledgeTermRequest) => unwrap<BizKnowledgeTerm>(http.post('/knowledge/terms', data)),
  deleteTerm: (id: number) => unwrap<void>(http.delete(`/knowledge/terms/${id}`)),
  searchTerms: (q: string, topK = 5) =>
    unwrap<VectorDocument[]>(http.get('/knowledge/terms/search', { params: { q, topK } })),
  /** 异步分批将全部业务术语重新写入向量库 */
  revectorizeAllTerms: () =>
    unwrap<{ jobId: number; status: string; message: string }>(http.post('/knowledge/terms/reindex')),
  pageDocs: (params?: PageParams) =>
    unwrap<PageResult<AgentKnowledgeDoc>>(
      http.get('/knowledge/docs', { params: pageQueryParams(params?.page, params?.size) }),
    ),
  listDocs: () =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<AgentKnowledgeDoc>>(http.get('/knowledge/docs', { params: { page, size } })),
    ),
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
  pageCharts: (params?: PageParams) =>
    unwrap<PageResult<import('./types').BiChartCard>>(
      http.get('/bi/charts', { params: pageQueryParams(params?.page, params?.size) }),
    ),
  listCharts: () =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').BiChartCard>>(http.get('/bi/charts', { params: { page, size } })),
    ),
  deleteReport: (id: number) => unwrap<void>(http.delete(`/bi/reports/${id}`)),
  refreshReport: (id: number) => unwrap<import('./types').BiChartCard>(http.post(`/bi/reports/${id}/refresh`)),
  drillReport: (id: number, column: string, value: string) =>
    unwrap<{ chart?: import('./types').ChartSpec; narrative?: string; query?: import('./types').AnalyticsQuery; success?: boolean; message?: string }>(
      http.post(`/bi/reports/${id}/drill`, { column, value }),
    ),
  scheduleReport: (id: number, cron: string, timezone = 'Asia/Shanghai') =>
    unwrap<void>(http.post(`/bi/reports/${id}/schedule`, { cron, timezone })),
  exportXlsx: (id: number) => http.get(`/bi/reports/${id}/export`, { responseType: 'blob' }),
  markVerified: (question: string, query: import('./types').AnalyticsQuery) =>
    unwrap<{ id: number }>(http.post('/bi/verified', { question, query })),
  pageDashboards: (params?: PageParams) =>
    unwrap<PageResult<import('./types').BiDashboard>>(
      http.get('/bi/dashboards', { params: pageQueryParams(params?.page, params?.size) }),
    ),
  listDashboards: () =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').BiDashboard>>(
        http.get('/bi/dashboards', { params: { page, size } }),
      ),
    ),
  getDashboard: (id: number) => unwrap<import('./types').BiDashboard>(http.get(`/bi/dashboards/${id}`)),
  saveDashboard: (body: { title: string; reportIds: number[]; chartTypes?: string[]; cron?: string; timezone?: string; filters?: import('./types').BiDashboard['filters'] }) =>
    unwrap<import('./types').BiDashboard>(http.post('/bi/dashboards', body)),
  updateDashboard: (id: number, body: { title?: string; reportIds?: number[]; chartTypes?: string[]; cron?: string; timezone?: string; filters?: import('./types').BiDashboard['filters'] }) =>
    unwrap<import('./types').BiDashboard>(http.put(`/bi/dashboards/${id}`, body)),
  composeDashboard: (body: { prompt: string; dashboardId?: number }) =>
    unwrap<import('./types').BiDashboard>(http.post('/bi/dashboards/ai', body)),
  patchDashboard: (id: number, prompt: string) =>
    unwrap<import('./types').BiDashboard>(http.post(`/bi/dashboards/${id}/patch-ai`, { prompt })),
  runDashboard: (id: number, filters?: import('./types').BiDashboard['filters']) =>
    unwrap<import('./types').BiDashboard>(http.post(`/bi/dashboards/${id}/run`, filters ?? {})),
  deleteDashboard: (id: number) => unwrap<void>(http.delete(`/bi/dashboards/${id}`)),
  deleteDashboardsBatch: (ids: number[]) => unwrap<void>(http.post('/bi/dashboards/batch-delete', { ids })),
  pageRowPolicies: (params?: PageParams & { datasetId?: number }) =>
    unwrap<PageResult<import('./types').BiRowPolicy>>(
      http.get('/bi/row-policies', {
        params: {
          ...pageQueryParams(params?.page, params?.size),
          ...(params?.datasetId != null ? { datasetId: params.datasetId } : {}),
        },
      }),
    ),
  listRowPolicies: (datasetId?: number) =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').BiRowPolicy>>(
        http.get('/bi/row-policies', { params: { page, size, ...(datasetId != null ? { datasetId } : {}) } }),
      ),
    ),
  saveRowPolicy: (body: import('./types').BiRowPolicy) =>
    unwrap<import('./types').BiRowPolicy>(http.post('/bi/row-policies', body)),
  deleteRowPolicy: (id: number) => unwrap<void>(http.delete(`/bi/row-policies/${id}`)),
  pageMandatoryFilters: (params?: PageParams & { datasetId?: number }) =>
    unwrap<PageResult<import('./types').BiMandatoryFilter>>(
      http.get('/bi/mandatory-filters', {
        params: {
          ...pageQueryParams(params?.page, params?.size),
          ...(params?.datasetId != null ? { datasetId: params.datasetId } : {}),
        },
      }),
    ),
  listMandatoryFilters: (datasetId?: number) =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').BiMandatoryFilter>>(
        http.get('/bi/mandatory-filters', {
          params: { page, size, ...(datasetId != null ? { datasetId } : {}) },
        }),
      ),
    ),
  saveMandatoryFilter: (body: import('./types').BiMandatoryFilter) =>
    unwrap<import('./types').BiMandatoryFilter>(http.post('/bi/mandatory-filters', body)),
  deleteMandatoryFilter: (id: number) => unwrap<void>(http.delete(`/bi/mandatory-filters/${id}`)),
}

export const conversationApi = {
  createSession: (triggerBy = 'ui') =>
    unwrap<import('./types').ConversationSession>(http.post('/conversation/sessions', null, { params: { triggerBy } })),
  getSession: (sessionKey: string) =>
    unwrap<import('./types').ConversationSessionItem>(http.get(`/conversation/sessions/${sessionKey}`)),
  renameSession: (sessionKey: string, title: string) =>
    unwrap<import('./types').ConversationSessionItem>(
      http.patch(`/conversation/sessions/${sessionKey}`, { title }),
    ),
  deleteSession: (sessionKey: string) => unwrap<void>(http.delete(`/conversation/sessions/${sessionKey}`)),
  pageSessions: (params?: PageParams) =>
    unwrap<PageResult<import('./types').ConversationSessionItem>>(
      http.get('/conversation/sessions', { params: pageQueryParams(params?.page, params?.size) }),
    ),
  listSessions: (limit = 40) =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').ConversationSessionItem>>(
        http.get('/conversation/sessions', { params: { page, size } }),
      ),
    ).then((rows) => rows.slice(0, limit)),
  listMessages: (sessionKey: string) =>
    unwrap<import('./types').ConversationMessage[]>(http.get(`/conversation/sessions/${sessionKey}/messages`)),
  sendMessage: (
    sessionKey: string,
    message: string,
    opts?: { autoCreateWarehouse?: boolean },
  ) =>
    unwrap<import('./types').AgentResponse>(
      http.post(
        `/conversation/sessions/${sessionKey}/messages`,
        {
          message,
          ...(opts?.autoCreateWarehouse != null ? { autoCreateWarehouse: opts.autoCreateWarehouse } : {}),
        },
        conversationLongHttpConfig(),
      ),
    ),
  getWorkflowSteps: (
    sessionKey: string,
    opts?: { anchor?: string; userIndex?: number; userCount?: number },
  ) =>
    unwrap<import('./types').WorkflowStepsPayload>(
      http.get(`/conversation/sessions/${sessionKey}/workflow-steps`, {
        params: {
          ...(opts?.anchor ? { anchor: opts.anchor } : {}),
          ...(opts?.userIndex != null && opts?.userCount != null
            ? { userIndex: opts.userIndex, userCount: opts.userCount }
            : {}),
        },
      }),
    ),
  patchWorkflowPlan: (sessionKey: string, patch: Record<string, unknown>) =>
    unwrap<{ planDraft: import('./types').WorkflowPlanDraft }>(
      http.patch(`/conversation/sessions/${sessionKey}/workflow-plan`, patch),
    ),
  regenerateWorkflowFlow: (sessionKey: string) =>
    unwrap<{ flowId?: number; link?: string }>(
      http.post(`/conversation/sessions/${sessionKey}/workflow-plan/regenerate-flow`),
    ),
  resumeAfterEtl: (sessionKey: string, flowId: number) =>
    unwrap<{ status: string; flowId: string }>(
      http.post(`/conversation/sessions/${sessionKey}/resume-after-etl`, null, { params: { flowId } }),
    ),
  focusWorkflowRound: (sessionKey: string, body: { question: string; userTurnIndex: number }) =>
    unwrap<{ status: string }>(http.post(`/conversation/sessions/${sessionKey}/workflow-focus`, body)),
  recheckAsk: (
    sessionKey: string,
    opts?: { question?: string; userTurnIndex?: number; autoCreateWarehouse?: boolean },
  ) =>
    unwrap<import('./types').AgentResponse>(
      http.post(`/conversation/sessions/${sessionKey}/recheck-ask`, null, {
        params: {
          ...(opts?.question ? { question: opts.question } : {}),
          ...(opts?.userTurnIndex != null ? { userTurnIndex: opts.userTurnIndex } : {}),
          ...(opts?.autoCreateWarehouse != null ? { autoCreateWarehouse: opts.autoCreateWarehouse } : {}),
        },
        ...conversationLongHttpConfig(),
      }),
    ),
  /** 直接问数：执行 SQL 与出图 */
  directAsk: (
    sessionKey: string,
    opts?: { question?: string; userTurnIndex?: number; autoCreateWarehouse?: boolean },
  ) =>
    unwrap<import('./types').AgentResponse>(
      http.post(`/conversation/sessions/${sessionKey}/confirm-ask`, null, {
        params: {
          ...(opts?.question ? { question: opts.question } : {}),
          ...(opts?.userTurnIndex != null ? { userTurnIndex: opts.userTurnIndex } : {}),
          ...(opts?.autoCreateWarehouse != null ? { autoCreateWarehouse: opts.autoCreateWarehouse } : {}),
        },
        ...conversationLongHttpConfig(),
      }),
    ),
  confirmAsk: (sessionKey: string) =>
    unwrap<import('./types').AgentResponse>(
      http.post(`/conversation/sessions/${sessionKey}/confirm-ask`, null, conversationLongHttpConfig()),
    ),
}

export const catalogApi = {
  pageVolumes: (params?: PageParams) =>
    unwrap<PageResult<import('./types').CatVolume>>(
      http.get('/catalog/volumes', { params: pageQueryParams(params?.page, params?.size) }),
    ),
  listVolumes: () =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').CatVolume>>(http.get('/catalog/volumes', { params: { page, size } })),
    ),
  saveVolume: (data: Partial<import('./types').CatVolume>) => unwrap(http.post('/catalog/volumes', data)),
  scanVolume: (id: number) => unwrap<{ objectCount: number }>(http.post(`/catalog/volumes/${id}/scan`)),
  ingestVolume: (id: number, sessionId?: string) =>
    unwrap(http.post(`/catalog/volumes/${id}/ingest`, null, { params: { sessionId } })),
  pageLineage: (params?: PageParams) =>
    unwrap<PageResult<Record<string, unknown>>>(
      http.get('/catalog/lineage', { params: pageQueryParams(params?.page, params?.size) }),
    ),
  pageTables: (params?: PageParams) =>
    unwrap<PageResult<Record<string, unknown>>>(
      http.get('/catalog/tables', { params: pageQueryParams(params?.page, params?.size) }),
    ),
}

export const semanticApi = {
  pageMetrics: (params?: PageParams & { status?: string; metricType?: string }) =>
    unwrap<PageResult<import('./types').SemMetric>>(
      http.get('/semantic/metrics', { params: pageSearchParams(params) }),
    ),
  listMetrics: (status?: string) =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').SemMetric>>(
        http.get('/semantic/metrics', { params: { page, size, ...(status ? { status } : {}) } }),
      ),
    ),
  saveMetric: (data: Partial<import('./types').SemMetric>) => unwrap(http.post('/semantic/metrics', data)),
  deleteMetric: (id: number) => unwrap(http.delete(`/semantic/metrics/${id}`)),
  submitMetric: (id: number) => unwrap(http.post(`/semantic/metrics/${id}/submit`)),
  publishMetric: (id: number) =>
    unwrap<import('./types').MetricPublishResult>(http.post(`/semantic/metrics/${id}/publish`)),
  governanceSettings: () =>
    unwrap<{ metricPublishApproval: boolean }>(http.get('/semantic/governance/settings')),
  pageDimensions: (params?: PageParams & { status?: string }) =>
    unwrap<PageResult<import('./types').SemDimension>>(
      http.get('/semantic/dimensions', { params: pageSearchParams(params) }),
    ),
  listDimensions: (status?: string) =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').SemDimension>>(
        http.get('/semantic/dimensions', { params: { page, size, ...(status ? { status } : {}) } }),
      ),
    ),
  saveDimension: (data: Partial<import('./types').SemDimension>) => unwrap(http.post('/semantic/dimensions', data)),
  deleteDimension: (id: number) => unwrap(http.delete(`/semantic/dimensions/${id}`)),
  submitDimension: (id: number) => unwrap(http.post(`/semantic/dimensions/${id}/submit`)),
  deriveMetricFromDimension: (
    dimensionId: number,
    body?: import('./types').DeriveMetricFromDimensionRequest,
  ) =>
    unwrap<import('./types').SemanticDeriveResult>(
      http.post(`/semantic/dimensions/${dimensionId}/derive-metric`, body ?? {}),
    ),
  deriveDimensionFromMetric: (metricId: number, body?: import('./types').DeriveDimensionFromMetricRequest) =>
    unwrap<import('./types').SemanticDeriveResult>(
      http.post(`/semantic/metrics/${metricId}/derive-dimension`, body ?? {}),
    ),
  pageEntities: (params?: PageParams & { status?: string }) =>
    unwrap<PageResult<import('./types').SemEntity>>(
      http.get('/semantic/entities', {
        params: {
          ...pageQueryParams(params?.page, params?.size),
          ...(params?.status ? { status: params.status } : {}),
        },
      }),
    ),
  listEntities: (status?: string) =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').SemEntity>>(
        http.get('/semantic/entities', { params: { page, size, ...(status ? { status } : {}) } }),
      ),
    ),
  saveEntity: (data: Partial<import('./types').SemEntity>) => unwrap(http.post('/semantic/entities', data)),
  deleteEntity: (id: number) => unwrap(http.delete(`/semantic/entities/${id}`)),
  pageBindings: (params?: PageParams & { datasetId?: number }) =>
    unwrap<PageResult<import('./types').SemBinding>>(
      http.get('/semantic/bindings', {
        params: {
          ...pageQueryParams(params?.page, params?.size),
          ...(params?.datasetId != null ? { datasetId: params.datasetId } : {}),
        },
      }),
    ),
  listBindings: (datasetId?: number) =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').SemBinding>>(
        http.get('/semantic/bindings', { params: { page, size, ...(datasetId != null ? { datasetId } : {}) } }),
      ),
    ),
  saveBinding: (data: Partial<import('./types').SemBinding>) => unwrap(http.post('/semantic/bindings', data)),
  deleteBinding: (id: number) => unwrap(http.delete(`/semantic/bindings/${id}`)),
  discoverDataset: (datasetId: number) =>
    unwrap<import('./types').SemDiscoverRun>(http.post(`/semantic/discover/dataset/${datasetId}`)),
  pageDiscoverRuns: (params?: PageParams) =>
    unwrap<PageResult<import('./types').SemDiscoverRun>>(
      http.get('/semantic/discover/runs', { params: pageQueryParams(params?.page, params?.size) }),
    ),
  listDiscoverRuns: (limit = 50) =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').SemDiscoverRun>>(
        http.get('/semantic/discover/runs', { params: { page, size } }),
      ),
    ).then((rows) => rows.slice(0, limit)),
  listPublishedMetrics: () => unwrap<import('./types').SemMetric[]>(http.get('/semantic/metrics/published')),
  metricDetail: (code: string) =>
    unwrap<Record<string, unknown>>(http.get(`/semantic/metrics/${encodeURIComponent(code)}/detail`)),
  sqlPreview: (code: string, query?: import('./types').AnalyticsQuery) =>
    unwrap<unknown>(http.post(`/semantic/metrics/${encodeURIComponent(code)}/sql-preview`, query ?? {})),
  materializePlan: (body: { tableCode?: string; dimensionColumns?: string[]; metricColumns?: string[] }) =>
    unwrap<Record<string, unknown>>(http.post('/semantic/metrics/materialize-plan', body)),
  pageDerivedDatasets: (params?: PageParams & { status?: string }) =>
    unwrap<PageResult<import('./types').SemDerivedDataset>>(
      http.get('/semantic/derived-datasets', { params: pageSearchParams(params) }),
    ),
  saveDerivedDataset: (data: Partial<import('./types').SemDerivedDataset>) =>
    unwrap(http.post('/semantic/derived-datasets', data)),
  publishDerivedDataset: (id: number) => unwrap(http.post(`/semantic/derived-datasets/${id}/publish`)),
  deleteDerivedDataset: (id: number) => unwrap(http.delete(`/semantic/derived-datasets/${id}`)),
  validateModel: (body: { scope?: string; ref?: string }) =>
    unwrap<Record<string, unknown>>(http.post('/semantic/model/validate', body)),
  modelGraph: () => unwrap<Record<string, unknown>>(http.get('/semantic/model/graph')),
  metricLogic: (code: string) =>
    unwrap<Record<string, unknown>>(http.get(`/semantic/metrics/${encodeURIComponent(code)}/logic`)),
  queryMetricsOsi: (body: Record<string, unknown>) =>
    unwrap<Record<string, unknown>>(http.post('/semantic/metrics/query', body)),
  verifyMaterialization: (body: { derivedDatasetCode?: string; mode?: string }) =>
    unwrap<Record<string, unknown>>(http.post('/semantic/model/verify', body)),
  bootstrapDatasetSemantics: (datasetId: number) =>
    unwrap<Record<string, unknown>>(http.post(`/semantic/bootstrap/dataset/${datasetId}`)),
  attributeMetrics: (body: {
    metricCode: string
    baselineStart?: string
    currentStart?: string
    timeColumn?: string
  }) => unwrap<Record<string, unknown>>(http.post('/semantic/attribution/metrics', body)),
  duplicateMetrics: () =>
    unwrap<Record<string, unknown>[]>(http.get('/semantic/governance/duplicate-metrics')),
}

export const standardsApi = {
  pageUnits: (params?: PageParams) =>
    unwrap<PageResult<import('./types').StdUnit>>(
      http.get('/standards/units', { params: pageSearchParams(params) }),
    ),
  listUnits: () =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').StdUnit>>(http.get('/standards/units', { params: { page, size } })),
    ),
  saveUnit: (body: import('./types').StdUnit) => unwrap(http.post('/standards/units', body)),
  pageCodeSets: (params?: PageParams) =>
    unwrap<PageResult<import('./types').StdCodeSet>>(
      http.get('/standards/code-sets', { params: pageSearchParams(params) }),
    ),
  listCodeSets: () =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').StdCodeSet>>(
        http.get('/standards/code-sets', { params: { page, size } }),
      ),
    ),
  saveCodeSet: (body: import('./types').StdCodeSet) => unwrap(http.post('/standards/code-sets', body)),
  pageFields: (params?: PageParams) =>
    unwrap<PageResult<import('./types').StdField>>(
      http.get('/standards/fields', { params: pageSearchParams(params) }),
    ),
  listFields: () =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').StdField>>(http.get('/standards/fields', { params: { page, size } })),
    ),
  saveField: (body: import('./types').StdField) => unwrap(http.post('/standards/fields', body)),
}

export const governanceApi = {
  pagePendingApprovals: (params?: PageParams) =>
    unwrap<PageResult<import('./types').GovApproval>>(
      http.get('/governance/approvals/pending', { params: pageQueryParams(params?.page, params?.size) }),
    ),
  pagePendingApprovalsReview: (params?: PageParams) =>
    governanceApi.pageApprovalsReview({ ...params, status: 'pending' }),
  pageApprovalsReview: (params?: PageParams & { status?: 'pending' | 'decided' | 'approved' | 'rejected' }) =>
    unwrap<PageResult<import('./types').GovApprovalReviewView>>(
      http.get('/governance/approvals/review', {
        params: {
          ...pageQueryParams(params?.page, params?.size),
          status: params?.status ?? 'pending',
        },
      }),
    ),
  getApprovalReview: (id: number) =>
    unwrap<import('./types').GovApprovalReviewView>(http.get(`/governance/approvals/${id}/review`)),
  pendingApprovals: () =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').GovApproval>>(
        http.get('/governance/approvals/pending', { params: { page, size } }),
      ),
    ),
  decide: (id: number, approve: boolean) =>
    unwrap(http.post(`/governance/approvals/${id}/decide`, null, { params: { approve }, timeout: 180_000 })),
}

export const platformJobApi = {
  page: (params?: PageParams) =>
    unwrap<PageResult<import('./types').PlatformJob>>(
      http.get('/platform/jobs', { params: pageQueryParams(params?.page, params?.size) }),
    ),
  list: (limit = 50) =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').PlatformJob>>(http.get('/platform/jobs', { params: { page, size } })),
    ).then((rows) => rows.slice(0, limit)),
  get: (id: number) => unwrap<import('./types').PlatformJob>(http.get(`/platform/jobs/${id}`)),
}

export const qualityApi = {
  overview: () => unwrap<import('./types').DqOverview>(http.get('/quality/overview')),
  templates: () => unwrap<import('./types').DqTemplate[]>(http.get('/quality/templates')),
  pageMonitors: (params?: PageParams & { datasetId?: number }) =>
    unwrap<PageResult<import('./types').DqMonitor>>(
      http.get('/quality/monitors', {
        params: {
          ...pageQueryParams(params?.page, params?.size),
          ...(params?.datasetId != null ? { datasetId: params.datasetId } : {}),
        },
      }),
    ),
  monitors: (datasetId?: number) =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').DqMonitor>>(
        http.get('/quality/monitors', {
          params: { page, size, ...(datasetId != null ? { datasetId } : {}) },
        }),
      ),
    ),
  saveMonitor: (body: Partial<import('./types').DqMonitor>) =>
    unwrap<import('./types').DqMonitor>(http.post('/quality/monitors', body)),
  deleteMonitor: (id: number) => unwrap<void>(http.delete(`/quality/monitors/${id}`)),
  pageChecks: (monitorId: number, params?: PageParams) =>
    unwrap<PageResult<import('./types').DqCheckView>>(
      http.get(`/quality/monitors/${monitorId}/checks`, {
        params: pageQueryParams(params?.page, params?.size),
      }),
    ),
  checks: (monitorId: number) =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').DqCheckView>>(
        http.get(`/quality/monitors/${monitorId}/checks`, { params: { page, size } }),
      ),
    ),
  saveCheck: (monitorId: number, body: Partial<import('./types').DqCheck>) =>
    unwrap<import('./types').DqCheck>(http.post(`/quality/monitors/${monitorId}/checks`, body)),
  deleteCheck: (id: number) => unwrap<void>(http.delete(`/quality/checks/${id}`)),
  aiApply: (monitorId: number, text: string) =>
    unwrap<import('./types').DqAiApplyResult>(http.post(`/quality/monitors/${monitorId}/ai-apply`, { text })),
  pageSubscriptions: (monitorId: number, params?: PageParams) =>
    unwrap<PageResult<import('./types').DqAlertSubscription>>(
      http.get(`/quality/monitors/${monitorId}/subscriptions`, {
        params: pageQueryParams(params?.page, params?.size),
      }),
    ),
  subscriptions: (monitorId: number) =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').DqAlertSubscription>>(
        http.get(`/quality/monitors/${monitorId}/subscriptions`, { params: { page, size } }),
      ),
    ),
  saveSubscription: (monitorId: number, body: Partial<import('./types').DqAlertSubscription>) =>
    unwrap<import('./types').DqAlertSubscription>(http.post(`/quality/monitors/${monitorId}/subscriptions`, body)),
  deleteSubscription: (id: number) => unwrap<void>(http.delete(`/quality/subscriptions/${id}`)),
  run: (monitorId: number) =>
    unwrap<import('./types').DqCheckRun[]>(http.post(`/quality/monitors/${monitorId}/run`)),
}

export const pillarsApi = {
  pageDqRules: (params?: PageParams) =>
    unwrap<PageResult<Record<string, unknown>>>(
      http.get('/quality/rules', { params: pageQueryParams(params?.page, params?.size) }),
    ),
  listDqRules: () =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<Record<string, unknown>>>(http.get('/quality/rules', { params: { page, size } })),
    ),
  saveDqRule: (body: Record<string, unknown>) => unwrap(http.post('/quality/rules', body)),
  runDqRule: (id: number) => unwrap<Record<string, unknown>>(http.post(`/quality/rules/${id}/run`)),
  unityOntology: () => unwrap<Record<string, unknown>>(http.get('/unity/ontology')),
  nl2sql: (query: string) => unwrap<Record<string, unknown>>(http.post('/unity/nl2sql', { query })),
  nl2sqlAccuracy: () => unwrap<Record<string, number>>(http.get('/unity/accuracy-estimate')),
  tcCatalogOverview: () => unwrap<Record<string, number>>(http.get('/tc-catalog/overview')),
  tcLineageGraph: () => unwrap<Record<string, unknown>>(http.get('/tc-catalog/lineage/graph')),
  owaspMatrix: () => unwrap<Record<string, unknown>[]>(http.get('/security/owasp-llm')),
  pagePendingConfirmations: (params?: PageParams) =>
    unwrap<PageResult<Record<string, unknown>>>(
      http.get('/security/confirmations/pending', { params: pageQueryParams(params?.page, params?.size) }),
    ),
  pendingConfirmations: () =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<Record<string, unknown>>>(
        http.get('/security/confirmations/pending', { params: { page, size } }),
      ),
    ),
  decideConfirmation: (id: number, approve: boolean) =>
    unwrap(http.post(`/security/confirmations/${id}/decide`, null, { params: { approve } })),
}

export const flywheelApi = {
  summary: (days = 7) =>
    unwrap<Record<string, unknown>>(http.get('/analytics/flywheel/summary', { params: { days } })),
  pageEvents: (params?: PageParams) =>
    unwrap<PageResult<Record<string, unknown>>>(
      http.get('/analytics/flywheel/events', { params: pageQueryParams(params?.page, params?.size) }),
    ),
  pageInsights: (params?: PageParams & { status?: string }) =>
    unwrap<PageResult<Record<string, unknown>>>(
      http.get('/analytics/flywheel/insights', {
        params: { ...pageQueryParams(params?.page, params?.size), status: params?.status },
      }),
    ),
  refreshInsights: () => unwrap<Record<string, unknown>>(http.post('/analytics/flywheel/insights/refresh')),
  dismissInsight: (id: number) =>
    unwrap<Record<string, unknown>>(http.post(`/analytics/flywheel/insights/${id}/dismiss`)),
  applyInsight: (id: number) =>
    unwrap<Record<string, unknown>>(http.post(`/analytics/flywheel/insights/${id}/apply`)),
  pageActionLog: (params?: PageParams) =>
    unwrap<PageResult<Record<string, unknown>>>(
      http.get('/analytics/flywheel/action-log', { params: pageQueryParams(params?.page, params?.size) }),
    ),
  config: () => unwrap<Record<string, unknown>>(http.get('/analytics/flywheel/config')),
  importPharmaGolden: (filePath?: string) =>
    unwrap<Record<string, unknown>>(http.post('/analytics/flywheel/golden/import-pharma', null, { params: { filePath } })),
}

export const harnessApi = {
  evalSummary: (limit = 100) => unwrap<Record<string, unknown>>(http.get('/harness/eval/summary', { params: { limit } })),
  runGoldenEval: () => unwrap<Record<string, unknown>>(http.post('/harness/eval/golden/run')),
  pageGolden: (params?: PageParams) =>
    unwrap<PageResult<import('./types').HarnessEvalGolden>>(
      http.get('/harness/eval/golden', { params: pageQueryParams(params?.page, params?.size) }),
    ),
  listGolden: () =>
    fetchAllRecords((page, size) =>
      unwrap<PageResult<import('./types').HarnessEvalGolden>>(
        http.get('/harness/eval/golden', { params: { page, size } }),
      ),
    ),
  saveGolden: (body: import('./types').HarnessEvalGolden) =>
    unwrap<import('./types').HarnessEvalGolden>(http.post('/harness/eval/golden', body)),
  deleteGolden: (id: number) => unwrap<void>(http.delete(`/harness/eval/golden/${id}`)),
  goldenFromVerified: (verifiedId: number) =>
    unwrap<import('./types').HarnessEvalGolden>(http.post(`/harness/eval/golden/from-verified/${verifiedId}`)),
  supplyChain: () => unwrap<Record<string, string>>(http.get('/harness/security/supply-chain')),
  listSkills: (lineOfBusiness?: string) =>
    unwrap(http.get('/harness/skills', { params: { lineOfBusiness } })),
  listSops: () => unwrap(http.get('/harness/knowledge/sops')),
}
