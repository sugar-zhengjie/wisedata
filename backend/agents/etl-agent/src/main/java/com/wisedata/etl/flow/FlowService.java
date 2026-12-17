package com.wisedata.etl.flow;

import com.wisedata.common.auth.ProjectPermission;
import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.auth.ProjectAuthorizationService;
import com.wisedata.common.enums.EtlFlowStatus;
import com.wisedata.common.enums.JobRunStatus;
import com.wisedata.common.enums.EtlNodeType;
import com.wisedata.common.enums.RunMode;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.common.exception.BizException;
import com.wisedata.common.enums.PlatformJobType;
import com.wisedata.core.config.EtlProperties;
import com.wisedata.core.datasource.model.ColumnSchema;
import com.wisedata.core.datasource.model.QueryResult;
import com.wisedata.core.platform.PlatformJobService;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.warehouse.EtlNodeWarehouseService;
import com.wisedata.core.warehouse.WarehouseTableNaming;
import com.wisedata.core.entity.GovApproval;
import com.wisedata.core.mapper.GovApprovalMapper;
import com.wisedata.core.entity.*;
import com.wisedata.core.mapper.*;
import com.wisedata.etl.flow.dto.FlowDetailResponse;
import com.wisedata.etl.flow.dto.FlowSaveRequest;
import com.wisedata.etl.flow.dto.JobDetailResponse;
import com.wisedata.etl.flow.dto.PreviewResult;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class FlowService {

    private final EtlFlowMapper flowMapper;
    private final EtlFlowNodeMapper nodeMapper;
    private final EtlFlowEdgeMapper edgeMapper;
    private final EtlNodeTemplateMapper templateMapper;
    private final EtlJobRunMapper jobRunMapper;
    private final EtlNodeRunMapper nodeRunMapper;
    private final EtlNodeDatasetMapper nodeDatasetMapper;
    private final DagExecutionEngine dagExecutionEngine;
    private final ObjectMapper objectMapper;
    private final JobCancellationRegistry cancellationRegistry;
    private final EtlProperties etlProperties;
    private final GovApprovalMapper govApprovalMapper;
    private final ProjectAuthorizationService projectAuthorizationService;
    private final EtlFlowGraphValidator flowGraphValidator;
    private final PlatformJobService platformJobService;
    private final EtlNodeWarehouseService etlNodeWarehouseService;
    private final DatasetService datasetService;
    private final EtlNodeRerunWorker etlNodeRerunWorker;

    /**
     * 查询所有 ETL 流程列表。
     *
     * @return 按 ID 降序排列的流程列表
     */
    public List<EtlFlow> listFlows() {
        return flowMapper.selectList(new LambdaQueryWrapper<EtlFlow>()
                .eq(EtlFlow::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(EtlFlow::getId));
    }

    /**
     * 获取指定流程的详情，含节点与边。
     *
     * @param flowId 流程 ID
     * @return 流程详情响应
     */
    public FlowDetailResponse getFlow(Long flowId) {
        EtlFlow flow = requireFlow(flowId);
        FlowDetailResponse resp = new FlowDetailResponse();
        resp.setId(flow.getId());
        resp.setName(flow.getName());
        resp.setDescription(flow.getDescription());
        resp.setOutputDatasetId(flow.getOutputDatasetId());
        resp.setStatus(flow.getStatus());
        resp.setNodes(nodeMapper.selectList(new LambdaQueryWrapper<EtlFlowNode>().eq(EtlFlowNode::getFlowId, flowId)));
        resp.setEdges(edgeMapper.selectList(new LambdaQueryWrapper<EtlFlowEdge>().eq(EtlFlowEdge::getFlowId, flowId)));
        return resp;
    }

    /**
     * 保存或更新 ETL 流程及其节点、边。
     *
     * @param request 流程保存请求
     * @return 保存后的流程实体
     */
    @Transactional
    public EtlFlow saveFlow(FlowSaveRequest request) {
        projectAuthorizationService.assertPermission(ProjectPermission.ETL_WRITE);
        String newHash = FlowGraphLogicHasher.hash(request);
        EtlFlow flow = new EtlFlow();
        flow.setId(request.getId());
        flow.setName(request.getName());
        flow.setDescription(request.getDescription());
        flow.setSourceSessionKey(request.getSourceSessionKey());
        flow.setOutputDatasetId(request.getOutputDatasetId());
        flow.setEnabled(true);
        flow.setUpdatedAt(LocalDateTime.now());
        flow.setProjectId(ProjectContextHolder.requireProjectId());
        if (flow.getId() == null) {
            flow.setVersion(1);
            flow.setStatus(EtlFlowStatus.DRAFT.name());
            flow.setLogicGraphHash(newHash);
            flow.setCreatedAt(LocalDateTime.now());
            flowMapper.insert(flow);
        } else {
            EtlFlow existing = requireFlow(flow.getId());
            flow.setVersion(existing.getVersion());
            flow.setCreatedAt(existing.getCreatedAt());
            if (etlProperties.isReapprovalOnGraphChange()
                    && existing.getLogicGraphHash() != null
                    && !existing.getLogicGraphHash().equals(newHash)) {
                flow.setStatus(EtlFlowStatus.DRAFT.name());
                cancelPendingApprovals(flow.getId());
            } else {
                flow.setStatus(existing.getStatus());
            }
            flow.setLogicGraphHash(newHash);
            flow.setProjectId(existing.getProjectId());
            if (flow.getSourceSessionKey() == null) {
                flow.setSourceSessionKey(existing.getSourceSessionKey());
            }
            flowMapper.updateById(flow);
            nodeMapper.delete(new LambdaQueryWrapper<EtlFlowNode>().eq(EtlFlowNode::getFlowId, flow.getId()));
            edgeMapper.delete(new LambdaQueryWrapper<EtlFlowEdge>().eq(EtlFlowEdge::getFlowId, flow.getId()));
        }
        if (request.getNodes() != null) {
            for (var n : request.getNodes()) {
                EtlNodeType nodeType = n.getNodeType() != null ? EtlNodeType.from(n.getNodeType()) : EtlNodeType.FILTER_ROWS;
                EtlNodeConfigValidator.validate(n.getNodeKey(), n.getNodeName(), nodeType, n.getNodeConfigJson(), n.getPrompt());
                EtlFlowNode node = new EtlFlowNode();
                node.setFlowId(flow.getId());
                node.setNodeKey(n.getNodeKey());
                node.setNodeName(n.getNodeName());
                node.setNodeType(nodeType.name());
                node.setPositionX(n.getPositionX());
                node.setPositionY(n.getPositionY());
                node.setInputDatasetRefs(n.getInputDatasetRefs());
                if (n.getTemplateId() != null) {
                    EtlNodeTemplate template = templateMapper.selectById(n.getTemplateId());
                    if (template != null) {
                        node.setPrompt(applyTemplate(template.getFixedPromptTemplate(), n));
                    }
                } else {
                    node.setPrompt(n.getPrompt());
                }
                node.setNodeConfigJson(n.getNodeConfigJson());
                node.setTemplateId(n.getTemplateId());
                node.setTargetLayer(n.getTargetLayer());
                node.setOutputDatasetCode(n.getOutputDatasetCode());
                node.setCreatedAt(LocalDateTime.now());
                node.setUpdatedAt(LocalDateTime.now());
                nodeMapper.insert(node);
            }
        }
        syncFlowOutputHint(flow, request.getNodes());
        if (request.getEdges() != null) {
            Set<String> nodeKeys = request.getNodes() == null ? Set.of()
                    : request.getNodes().stream().map(com.wisedata.etl.flow.dto.FlowNodeRequest::getNodeKey).collect(Collectors.toSet());
            for (var e : request.getEdges()) {
                if (request.getNodes() != null && (!nodeKeys.contains(e.getFromNodeKey()) || !nodeKeys.contains(e.getToNodeKey()))) {
                    throw new BizException("edge references unknown node: " + e.getFromNodeKey() + " -> " + e.getToNodeKey());
                }
                EtlFlowEdge edge = new EtlFlowEdge();
                edge.setFlowId(flow.getId());
                edge.setFromNodeKey(e.getFromNodeKey());
                edge.setToNodeKey(e.getToNodeKey());
                edge.setCreatedAt(LocalDateTime.now());
                edgeMapper.insert(edge);
            }
        }
        return flow;
    }

    /**
     * 删除指定流程及其节点、边。
     *
     * @param flowId 流程 ID
     */
    public void deleteFlow(Long flowId) {
        projectAuthorizationService.assertPermission(ProjectPermission.ETL_WRITE);
        nodeMapper.delete(new LambdaQueryWrapper<EtlFlowNode>().eq(EtlFlowNode::getFlowId, flowId));
        edgeMapper.delete(new LambdaQueryWrapper<EtlFlowEdge>().eq(EtlFlowEdge::getFlowId, flowId));
        flowMapper.deleteById(flowId);
    }

    /**
     * 查询所有启用的节点模板。
     *
     * @return 节点模板列表
     */
    public List<EtlNodeTemplate> listTemplates() {
        return templateMapper.selectList(new LambdaQueryWrapper<EtlNodeTemplate>()
                .eq(EtlNodeTemplate::getEnabled, true));
    }

    /**
     * 以指定模式运行整个流程。
     *
     * @param flowId    流程 ID
     * @param mode      运行模式
     * @param triggerBy 触发者标识
     * @return 作业运行记录
     */
    public EtlJobRun runFlow(Long flowId, RunMode mode, String triggerBy) {
        if (mode == RunMode.FULL) {
            projectAuthorizationService.assertPermission(ProjectPermission.ETL_RUN_FULL);
        } else {
            projectAuthorizationService.assertPermission(ProjectPermission.ETL_RUN_PREVIEW);
        }
        EtlFlow flow = requireFlow(flowId);
        if (mode == RunMode.FULL && etlProperties.isRequireApprovalForFull()) {
            if (!EtlFlowStatus.APPROVED.name().equals(flow.getStatus())) {
                throw new BizException("flow must be APPROVED before FULL run, current: " + flow.getStatus());
            }
            flowGraphValidator.validateForFullRun(flowId);
        }
        Long platformJobId = null;
        if (mode == RunMode.FULL
                && flow.getSourceSessionKey() != null
                && !flow.getSourceSessionKey().isBlank()) {
            var pj = platformJobService.create(PlatformJobType.ETL_FLOW, "etl_flow", flowId,
                    flow.getSourceSessionKey(), triggerBy);
            platformJobService.markRunning(pj.getId());
            platformJobId = pj.getId();
        }
        EtlJobRun run = dagExecutionEngine.execute(flowId, mode, triggerBy, null);
        if (platformJobId != null) {
            JobRunStatus st;
            try {
                st = JobRunStatus.valueOf(run.getStatus());
            } catch (IllegalArgumentException ex) {
                st = JobRunStatus.FAILED;
            }
            platformJobService.markFinished(platformJobId, st, run.getErrorMsg());
        }
        return run;
    }

    @Transactional
    public EtlFlow submitForApproval(Long flowId, String submittedBy) {
        projectAuthorizationService.assertPermission(ProjectPermission.ETL_SUBMIT);
        EtlFlow flow = requireFlow(flowId);
        if (!EtlFlowStatus.DRAFT.name().equals(flow.getStatus())
                && !EtlFlowStatus.REJECTED.name().equals(flow.getStatus())) {
            throw new BizException("only DRAFT/REJECTED flow can be submitted");
        }
        flowGraphValidator.validateForApproval(flowId);
        flow.setStatus(EtlFlowStatus.PENDING_APPROVAL.name());
        flow.setSubmittedBy(submittedBy);
        flow.setUpdatedAt(LocalDateTime.now());
        flowMapper.updateById(flow);
        GovApproval approval = new GovApproval();
        approval.setTargetType("etl_flow");
        approval.setTargetId(flowId);
        approval.setStatus(SemanticStatus.PENDING_APPROVAL.name());
        approval.setSubmittedBy(submittedBy);
        approval.setCreatedAt(LocalDateTime.now());
        approval.setProjectId(ProjectContextHolder.requireProjectId());
        govApprovalMapper.insert(approval);
        return flow;
    }

    private void cancelPendingApprovals(Long flowId) {
        govApprovalMapper.selectList(new LambdaQueryWrapper<GovApproval>()
                        .eq(GovApproval::getTargetType, "etl_flow")
                        .eq(GovApproval::getTargetId, flowId)
                        .eq(GovApproval::getStatus, SemanticStatus.PENDING_APPROVAL.name()))
                .forEach(a -> {
                    a.setStatus(SemanticStatus.REJECTED.name());
                    a.setComment("cancelled: flow graph changed");
                    a.setDecidedAt(LocalDateTime.now());
                    govApprovalMapper.updateById(a);
                });
    }

    /**
     * 预览整个流程的执行结果。
     *
     * @param flowId 流程 ID
     * @return 预览结果
     */
    public PreviewResult previewFlow(Long flowId) {
        return previewFlow(flowId, false);
    }

    public PreviewResult previewFlow(Long flowId, boolean refresh) {
        projectAuthorizationService.assertPermission(ProjectPermission.ETL_RUN_PREVIEW);
        return readWarehousePreview(flowId, null);
    }

    /**
     * 预览指定节点及其上游节点的执行结果。
     *
     * @param flowId  流程 ID
     * @param nodeKey 目标节点键
     * @return 预览结果
     */
    public PreviewResult previewNode(Long flowId, String nodeKey) {
        return previewNode(flowId, nodeKey, false);
    }

    public PreviewResult previewNode(Long flowId, String nodeKey, boolean refresh) {
        projectAuthorizationService.assertPermission(ProjectPermission.ETL_RUN_PREVIEW);
        return readWarehousePreview(flowId, nodeKey);
    }

    /**
     * 异步重跑至目标节点（含上游），完成后覆盖该节点 ETL 数仓表（及路径上各节点表）。
     *
     * @return 新建的作业记录（状态 RUNNING）
     */
    public EtlJobRun startNodeRerun(Long flowId, String nodeKey) {
        projectAuthorizationService.assertPermission(ProjectPermission.ETL_RUN_PREVIEW);
        requireFlow(flowId);
        EtlFlowNode target = nodeMapper.selectOne(new LambdaQueryWrapper<EtlFlowNode>()
                .eq(EtlFlowNode::getFlowId, flowId)
                .eq(EtlFlowNode::getNodeKey, nodeKey)
                .last("LIMIT 1"));
        if (target == null) {
            throw new BizException("node not found: " + nodeKey);
        }
        EtlJobRun job = dagExecutionEngine.createJobRecord(flowId, RunMode.NODE_RERUN, "rerun-node:" + nodeKey);
        ProjectContext ctx = ProjectContextHolder.get();
        if (ctx == null) {
            ctx = new ProjectContext(ProjectContextHolder.requireProjectId(), ProjectContextHolder.requireProjectCode());
        }
        etlNodeRerunWorker.rerun(job.getId(), flowId, nodeKey, ctx);
        return job;
    }

    /**
     * 分页查询作业运行记录。
     *
     * @param flowId 流程 ID，null 表示不限流程
     * @param page   页码
     * @param size   每页大小
     * @return 作业运行记录列表
     */
    public List<EtlJobRun> listJobs(Long flowId, long page, long size) {
        var wrapper = new LambdaQueryWrapper<EtlJobRun>().orderByDesc(EtlJobRun::getId);
        if (flowId != null) {
            wrapper.eq(EtlJobRun::getFlowId, flowId);
        }
        return jobRunMapper.selectPage(new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(page, size), wrapper).getRecords();
    }

    /**
     * 获取作业运行详情，含各节点运行记录。
     *
     * @param runId 作业运行 ID
     * @return 作业详情响应
     */
    public JobDetailResponse getJob(Long runId) {
        EtlJobRun job = jobRunMapper.selectById(runId);
        if (job == null) {
            throw new BizException("job not found");
        }
        JobDetailResponse resp = new JobDetailResponse();
        resp.setJobRun(job);
        resp.setNodeRuns(nodeRunMapper.selectList(new LambdaQueryWrapper<EtlNodeRun>()
                .eq(EtlNodeRun::getJobRunId, runId)
                .orderByAsc(EtlNodeRun::getId)));
        return resp;
    }

    /**
     * 取消正在运行的作业。
     *
     * @param runId 作业运行 ID
     */
    public void cancelJob(Long runId) {
        EtlJobRun job = jobRunMapper.selectById(runId);
        if (job == null) {
            throw new BizException("job not found");
        }
        if (JobRunStatus.RUNNING.name().equals(job.getStatus())) {
            cancellationRegistry.cancel(runId);
            job.setStatus(JobRunStatus.CANCELLED.name());
            job.setFinishedAt(LocalDateTime.now());
            jobRunMapper.updateById(job);
        }
    }

    /**
     * 从 ETL 节点数仓数据集读取预览（不执行 DAG），并附带各节点最近一次运行状态。
     */
    private PreviewResult readWarehousePreview(Long flowId, String targetNodeKey) {
        List<EtlFlowNode> ordered = dagExecutionEngine.listOrderedNodes(flowId, targetNodeKey);
        EtlJobRun activeRerun = findRunningNodeRerunJob(flowId);
        EtlJobRun statusJob = activeRerun != null ? activeRerun : findLatestJobForFlow(flowId);
        Long jobRunId = statusJob != null ? statusJob.getId() : null;
        List<PreviewResult.NodePreview> chain = new ArrayList<>();
        for (EtlFlowNode flowNode : ordered) {
            String nodeKey = flowNode.getNodeKey();
            EtlNodeRun latestRun = findNodeRunForPreview(flowId, nodeKey, activeRerun);
            String datasetCode = WarehouseTableNaming.etlNodeDatasetCode(flowId, nodeKey);
            DsDataset etlDataset = datasetService.findByCode(datasetCode);
            List<ColumnSchema> columns = List.of();
            List<Map<String, Object>> sample = List.of();
            Long rowCount = etlDataset != null ? etlDataset.getRowCount() : null;
            String warehouseTable = etlDataset != null ? etlDataset.getStorageRef() : null;
            if (StringUtils.hasText(warehouseTable)) {
                try {
                    QueryResult qr = etlNodeWarehouseService.loadNodeOutput(
                            warehouseTable, etlProperties.getPreviewMaxRows());
                    if (etlDataset != null) {
                        qr = datasetService.applyColumnLabels(etlDataset.getId(), qr);
                    }
                    if (qr.getColumns() != null) {
                        columns = qr.getColumns();
                    }
                    if (qr.getRows() != null) {
                        sample = qr.getRows();
                    }
                } catch (Exception ex) {
                    columns = columnsFromDatasetMeta(etlDataset, sample);
                }
            }
            String status = latestRun != null ? latestRun.getStatus() : null;
            if (!StringUtils.hasText(status) && sample.isEmpty()) {
                status = "NO_DATA";
            }
            chain.add(PreviewResult.NodePreview.builder()
                    .nodeKey(nodeKey)
                    .nodeName(flowNode.getNodeName())
                    .columns(columns)
                    .sample(sample)
                    .rowCount(rowCount != null ? rowCount : (latestRun != null ? latestRun.getRowCount() : 0L))
                    .status(status)
                    .runLog(latestRun != null ? latestRun.getRunLog() : null)
                    .errorLog(latestRun != null ? latestRun.getErrorLog() : null)
                    .build());
        }
        return PreviewResult.builder()
                .jobRunId(jobRunId != null && jobRunId > 0 ? jobRunId : null)
                .cached(true)
                .jobStatus(statusJob != null ? statusJob.getStatus() : null)
                .jobErrorMsg(statusJob != null ? statusJob.getErrorMsg() : null)
                .chain(chain)
                .build();
    }

    private EtlJobRun findLatestJobForFlow(Long flowId) {
        return jobRunMapper.selectOne(new LambdaQueryWrapper<EtlJobRun>()
                .eq(EtlJobRun::getFlowId, flowId)
                .orderByDesc(EtlJobRun::getId)
                .last("LIMIT 1"));
    }

    private EtlJobRun findRunningNodeRerunJob(Long flowId) {
        return jobRunMapper.selectOne(new LambdaQueryWrapper<EtlJobRun>()
                .eq(EtlJobRun::getFlowId, flowId)
                .eq(EtlJobRun::getRunMode, RunMode.NODE_RERUN.name())
                .eq(EtlJobRun::getStatus, JobRunStatus.RUNNING.name())
                .orderByDesc(EtlJobRun::getId)
                .last("LIMIT 1"));
    }

    private EtlNodeRun findNodeRunForPreview(Long flowId, String nodeKey, EtlJobRun preferJob) {
        if (preferJob != null && preferJob.getId() != null) {
            EtlNodeRun inJob = nodeRunMapper.selectOne(new LambdaQueryWrapper<EtlNodeRun>()
                    .eq(EtlNodeRun::getJobRunId, preferJob.getId())
                    .eq(EtlNodeRun::getNodeKey, nodeKey)
                    .orderByDesc(EtlNodeRun::getId)
                    .last("LIMIT 1"));
            if (inJob != null) {
                return inJob;
            }
        }
        return findLatestNodeRun(flowId, nodeKey);
    }

    private EtlNodeRun findLatestNodeRun(Long flowId, String nodeKey) {
        return nodeRunMapper.selectOne(new LambdaQueryWrapper<EtlNodeRun>()
                .eq(EtlNodeRun::getNodeKey, nodeKey)
                .inSql(EtlNodeRun::getJobRunId, "SELECT id FROM etl_job_run WHERE flow_id = " + flowId)
                .orderByDesc(EtlNodeRun::getId)
                .last("LIMIT 1"));
    }

    private record GraphSnapshot(EtlFlow flow, List<EtlFlowNode> nodes, List<EtlFlowEdge> edges, String logicHash) {
    }

    private GraphSnapshot loadGraphSnapshot(Long flowId) {
        EtlFlow flow = requireFlow(flowId);
        List<EtlFlowNode> nodes = nodeMapper.selectList(new LambdaQueryWrapper<EtlFlowNode>()
                .eq(EtlFlowNode::getFlowId, flowId));
        List<EtlFlowEdge> edges = edgeMapper.selectList(new LambdaQueryWrapper<EtlFlowEdge>()
                .eq(EtlFlowEdge::getFlowId, flowId));
        String logicHash = FlowGraphLogicHasher.hashGraph(nodes, edges, flow.getOutputDatasetId());
        return new GraphSnapshot(flow, nodes, edges, logicHash);
    }

    private List<ColumnSchema> columnsFromDatasetMeta(DsDataset etlDataset, List<Map<String, Object>> sample) {
        if (etlDataset == null) {
            if (sample == null || sample.isEmpty()) {
                return List.of();
            }
            Map<String, Object> first = sample.getFirst();
            return first.keySet().stream()
                    .map(name -> ColumnSchema.builder().name(name).nullable(true).comment(name).build())
                    .toList();
        }
        List<DsDatasetColumn> defs = datasetService.listColumns(etlDataset.getId());
        if (!defs.isEmpty()) {
            return defs.stream()
                    .map(c -> ColumnSchema.builder()
                            .name(c.getColumnName())
                            .type(c.getColumnType())
                            .nullable(Boolean.TRUE.equals(c.getNullableFlag()))
                            .comment(StringUtils.hasText(c.getColumnAlias()) ? c.getColumnAlias() : c.getColumnName())
                            .build())
                    .toList();
        }
        if (sample == null || sample.isEmpty()) {
            return List.of();
        }
        return sample.getFirst().keySet().stream()
                .map(name -> ColumnSchema.builder().name(name).nullable(true).comment(name).build())
                .toList();
    }

    /**
     * 将模板占位符替换为节点实际值。
     *
     * @param template 模板字符串
     * @param node     节点请求
     * @return 替换后的 prompt 文本
     */
    private String applyTemplate(String template, com.wisedata.etl.flow.dto.FlowNodeRequest node) {
        return template
                .replace("{inputDatasets}", node.getInputDatasetRefs() != null ? node.getInputDatasetRefs() : "")
                .replace("{userPrompt}", node.getPrompt() != null ? node.getPrompt() : "");
    }

    /**
     * 将旧版图（无 INPUT/OUTPUT）升级为显式输入/输出节点，保留原有清洗链。
     */
    @Transactional
    public FlowDetailResponse migrateToInputOutputModel(Long flowId) {
        projectAuthorizationService.assertPermission(ProjectPermission.ETL_WRITE);
        EtlFlow flow = requireFlow(flowId);
        List<EtlFlowNode> nodes = nodeMapper.selectList(new LambdaQueryWrapper<EtlFlowNode>()
                .eq(EtlFlowNode::getFlowId, flowId));
        List<EtlFlowEdge> edges = edgeMapper.selectList(new LambdaQueryWrapper<EtlFlowEdge>()
                .eq(EtlFlowEdge::getFlowId, flowId));
        boolean hasIo = nodes.stream().anyMatch(n -> EtlNodeType.INPUT.name().equalsIgnoreCase(n.getNodeType()))
                && nodes.stream().anyMatch(n -> EtlNodeType.OUTPUT.name().equalsIgnoreCase(n.getNodeType()));
        if (hasIo) {
            return getFlow(flowId);
        }
        String inputRefs = "[]";
        for (EtlFlowNode n : nodes) {
            if (n.getInputDatasetRefs() != null && !n.getInputDatasetRefs().isBlank()
                    && !"[]".equals(n.getInputDatasetRefs())) {
                inputRefs = n.getInputDatasetRefs();
                break;
            }
        }
        EtlFlowNode sinkClean = null;
        for (int i = nodes.size() - 1; i >= 0; i--) {
            EtlFlowNode n = nodes.get(i);
            if (StringUtils.hasText(n.getOutputDatasetCode()) && StringUtils.hasText(n.getTargetLayer())) {
                sinkClean = n;
                break;
            }
        }
        String outLayer = sinkClean != null ? sinkClean.getTargetLayer() : "dwd";
        String outCode = sinkClean != null ? sinkClean.getOutputDatasetCode() : "migrated_out";
        if (sinkClean != null) {
            sinkClean.setTargetLayer(null);
            sinkClean.setOutputDatasetCode(null);
            sinkClean.setUpdatedAt(LocalDateTime.now());
            nodeMapper.updateById(sinkClean);
        }
        EtlFlowNode inputNode = new EtlFlowNode();
        inputNode.setFlowId(flowId);
        inputNode.setNodeKey("input_migrated");
        inputNode.setNodeName("数据输入");
        inputNode.setNodeType(EtlNodeType.INPUT.name());
        inputNode.setInputDatasetRefs(inputRefs);
        inputNode.setPositionX(0);
        inputNode.setPositionY(0);
        inputNode.setCreatedAt(LocalDateTime.now());
        inputNode.setUpdatedAt(LocalDateTime.now());
        nodeMapper.insert(inputNode);

        EtlFlowNode outputNode = new EtlFlowNode();
        outputNode.setFlowId(flowId);
        outputNode.setNodeKey("output_migrated");
        outputNode.setNodeName("输出登记");
        outputNode.setNodeType(EtlNodeType.OUTPUT.name());
        outputNode.setTargetLayer(outLayer);
        outputNode.setOutputDatasetCode(outCode);
        outputNode.setPositionX(800);
        outputNode.setPositionY(0);
        outputNode.setCreatedAt(LocalDateTime.now());
        outputNode.setUpdatedAt(LocalDateTime.now());
        nodeMapper.insert(outputNode);

        Set<String> sources = nodes.stream()
                .filter(n -> edges.stream().noneMatch(e -> e.getToNodeKey().equals(n.getNodeKey())))
                .map(EtlFlowNode::getNodeKey)
                .collect(Collectors.toSet());
        if (sources.isEmpty() && !nodes.isEmpty()) {
            sources.add(nodes.getFirst().getNodeKey());
        }
        for (String src : sources) {
            EtlFlowEdge e = new EtlFlowEdge();
            e.setFlowId(flowId);
            e.setFromNodeKey("input_migrated");
            e.setToNodeKey(src);
            e.setCreatedAt(LocalDateTime.now());
            edgeMapper.insert(e);
        }
        String upstreamOfOutput = sinkClean != null ? sinkClean.getNodeKey()
                : (nodes.isEmpty() ? "input_migrated" : nodes.get(nodes.size() - 1).getNodeKey());
        EtlFlowEdge outEdge = new EtlFlowEdge();
        outEdge.setFlowId(flowId);
        outEdge.setFromNodeKey(upstreamOfOutput);
        outEdge.setToNodeKey("output_migrated");
        outEdge.setCreatedAt(LocalDateTime.now());
        edgeMapper.insert(outEdge);

        flow.setStatus(EtlFlowStatus.DRAFT.name());
        flow.setUpdatedAt(LocalDateTime.now());
        flowMapper.updateById(flow);
        cancelPendingApprovals(flowId);
        return getFlow(flowId);
    }

    private void syncFlowOutputHint(EtlFlow flow, List<com.wisedata.etl.flow.dto.FlowNodeRequest> nodes) {
        if (nodes == null) {
            return;
        }
        com.wisedata.etl.flow.dto.FlowNodeRequest output = null;
        for (var n : nodes) {
            if (EtlNodeType.OUTPUT.name().equalsIgnoreCase(n.getNodeType())) {
                output = n;
            }
        }
        if (output == null) {
            return;
        }
    }

    /**
     * 获取流程实体，不存在时抛出业务异常。
     *
     * @param flowId 流程 ID
     * @return 流程实体
     */
    private EtlFlow requireFlow(Long flowId) {
        EtlFlow flow = flowMapper.selectById(flowId);
        if (flow == null) {
            throw new BizException("flow not found");
        }
        Long projectId = flow.getProjectId() != null ? flow.getProjectId() : ProjectContextHolder.DEFAULT_PROJECT_ID;
        if (!projectId.equals(ProjectContextHolder.requireProjectId())) {
            throw new BizException("flow not in current project");
        }
        return flow;
    }
}
