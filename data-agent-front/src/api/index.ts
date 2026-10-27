import { http, unwrap } from './client'
import type {
  AgentKnowledgeDoc,
  AiModelConfig,
  BizKnowledgeTerm,
  DatasourceRequest,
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
  PreviewResult,
  QueryResult,
  RegisterOdsRequest,
  VectorDocument,
} from './types'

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
  list: () => unwrap<DsDataset[]>(http.get('/datasets')),
  get: (id: number) => unwrap<DsDataset>(http.get(`/datasets/${id}`)),
  columns: (id: number) => unwrap<DsDatasetColumn[]>(http.get(`/datasets/${id}/columns`)),
  save: (data: DatasetRequest) => unwrap<DsDataset>(http.post('/datasets', data)),
  registerOds: (data: RegisterOdsRequest) => unwrap<DsDataset>(http.post('/datasets/register-ods', data)),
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
    return unwrap<DsDataset>(http.post('/datasets/import/csv', form))
  },
  importExcel: (file: File, params: { code: string; name: string }) => {
    const form = new FormData()
    form.append('file', file)
    form.append('code', params.code)
    form.append('name', params.name)
    return unwrap<DsDataset>(http.post('/datasets/import/excel', form))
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
  listJobs: (params?: { flowId?: number; page?: number; size?: number }) =>
    unwrap<EtlJobRun[]>(http.get('/etl/jobs', { params })),
  getJob: (runId: number) => unwrap<JobDetailResponse>(http.get(`/etl/jobs/${runId}`)),
  cancelJob: (runId: number) => unwrap<{ status: string }>(http.post(`/etl/jobs/${runId}/cancel`)),
}

// ── Knowledge & Models ──
export const knowledgeApi = {
  listTerms: () => unwrap<BizKnowledgeTerm[]>(http.get('/knowledge/terms')),
  saveTerm: (data: KnowledgeTermRequest) => unwrap<BizKnowledgeTerm>(http.post('/knowledge/terms', data)),
  deleteTerm: (id: number) => unwrap<void>(http.delete(`/knowledge/terms/${id}`)),
  searchTerms: (q: string, topK = 5) =>
    unwrap<VectorDocument[]>(http.get('/knowledge/terms/search', { params: { q, topK } })),
  listDocs: () => unwrap<AgentKnowledgeDoc[]>(http.get('/knowledge/docs')),
  uploadDoc: (file: File, agentId = 'etl') => {
    const form = new FormData()
    form.append('file', file)
    form.append('agentId', agentId)
    return unwrap<AgentKnowledgeDoc>(http.post('/knowledge/docs', form))
  },
  reindexSchema: (datasetId: number) =>
    unwrap<{ status: string }>(http.post('/knowledge/schema/reindex', null, { params: { datasetId } })),
  searchSchema: (q: string, topK = 5) =>
    unwrap<VectorDocument[]>(http.get('/knowledge/schema/search', { params: { q, topK } })),
}

export const modelApi = {
  list: () => unwrap<AiModelConfig[]>(http.get('/models')),
  save: (data: ModelConfigRequest) => unwrap<AiModelConfig>(http.post('/models', data)),
  delete: (id: number) => unwrap<void>(http.delete(`/models/${id}`)),
}
