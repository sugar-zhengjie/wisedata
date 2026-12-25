package com.wisedata.etl.flow;

import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.EtlNodeType;
import com.wisedata.common.event.EtlFlowRunCompletedEvent;
import com.wisedata.common.enums.JobRunStatus;
import com.wisedata.common.enums.RunMode;
import com.wisedata.common.exception.BizException;
import com.wisedata.common.observability.StepTimings;
import com.wisedata.core.config.EtlProperties;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.datasource.model.ColumnSchema;
import com.wisedata.core.datasource.model.QueryResult;
import com.wisedata.core.entity.*;
import com.wisedata.core.mapper.*;
import com.wisedata.core.knowledge.SchemaVectorService;
import com.wisedata.core.quality.DataQualityService;
import com.wisedata.core.warehouse.EtlNodeWarehouseService;
import com.wisedata.core.warehouse.EtlNodeDatasetRegistrar;
import com.wisedata.core.warehouse.LayerDatasetRegistrar;
import com.wisedata.etl.agent.EtlCleanAgent;
import com.wisedata.etl.agent.QueryClarifyNormalizeAgent;
import com.wisedata.etl.agent.dto.NormalizedQueryResult;
import com.wisedata.etl.store.NodeTempDatasetStore;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class DagExecutionEngine {

    private final EtlFlowMapper flowMapper;
    private final EtlFlowNodeMapper nodeMapper;
    private final EtlFlowEdgeMapper edgeMapper;
    private final EtlJobRunMapper jobRunMapper;
    private final EtlNodeRunMapper nodeRunMapper;
    private final EtlNodeDatasetMapper nodeDatasetMapper;
    private final DatasetService datasetService;
    private final EtlNodeWarehouseService etlNodeWarehouseService;
    private final SchemaVectorService schemaVectorService;
    private final EtlCleanAgent etlCleanAgent;
    private final QueryClarifyNormalizeAgent queryClarifyNormalizeAgent;
    private final NodeTempDatasetStore tempStore;
    private final EtlProperties etlProperties;
    private final ObjectMapper objectMapper;
    private final JobCancellationRegistry cancellationRegistry;
    private final EtlNodeDatasetRegistrar etlNodeDatasetRegistrar;
    private final LayerDatasetRegistrar layerDatasetRegistrar;
    private final DataQualityService dataQualityService;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 按拓扑顺序执行 DAG 流程；加工节点默认按 node_config_json 本地直算（见 {@link EtlProperties#isAllowRuntimeAgentTransform()}）。
     *
     * @param flowId        流程 ID
     * @param mode          运行模式（全量/预览）
     * @param triggerBy     触发者标识
     * @param targetNodeKey 目标节点键，非 null 时仅执行该节点及其上游
     * @return 作业运行记录
     */
    public EtlJobRun execute(Long flowId, RunMode mode, String triggerBy, String targetNodeKey) {
        dataQualityService.assertEtlGate(flowId);
        EtlJobRun job = createJob(flowId, mode, triggerBy);
        cancellationRegistry.register(job.getId());
        return runJob(job, flowId, mode, targetNodeKey);
    }

    public EtlJobRun createJobRecord(Long flowId, RunMode mode, String triggerBy) {
        return createJob(flowId, mode, triggerBy);
    }

    public EtlJobRun runExistingJob(Long jobId, Long flowId, RunMode mode, String targetNodeKey,
                                    Long previousPreviewJobId) {
        EtlJobRun job = jobRunMapper.selectById(jobId);
        if (job == null) {
            throw new BizException("job not found: " + jobId);
        }
        if (!Objects.equals(job.getFlowId(), flowId)) {
            throw new BizException("job flow mismatch");
        }
        dataQualityService.assertEtlGate(flowId);
        cancellationRegistry.register(job.getId());
        return runJob(job, flowId, mode, targetNodeKey);
    }

    public List<EtlFlowNode> listOrderedNodes(Long flowId, String targetNodeKey) {
        List<EtlFlowNode> nodes = nodeMapper.selectList(new LambdaQueryWrapper<EtlFlowNode>()
                .eq(EtlFlowNode::getFlowId, flowId));
        List<EtlFlowEdge> edges = edgeMapper.selectList(new LambdaQueryWrapper<EtlFlowEdge>()
                .eq(EtlFlowEdge::getFlowId, flowId));
        return topologicalSort(nodes, edges, targetNodeKey);
    }

    private EtlJobRun runJob(EtlJobRun job, Long flowId, RunMode mode, String targetNodeKey) {
        EtlFlow flow = flowMapper.selectById(flowId);
        if (flow == null) {
            throw new BizException("flow not found");
        }
        List<EtlFlowNode> nodes = nodeMapper.selectList(new LambdaQueryWrapper<EtlFlowNode>()
                .eq(EtlFlowNode::getFlowId, flowId));
        List<EtlFlowEdge> edges = edgeMapper.selectList(new LambdaQueryWrapper<EtlFlowEdge>()
                .eq(EtlFlowEdge::getFlowId, flowId));

        List<EtlFlowNode> ordered = topologicalSort(nodes, edges, targetNodeKey);
        long jobStartNanos = StepTimings.start();
        String jobTrace = "etl-job-" + job.getId();
        log.info("[{}] job start flowId={} flowName={} mode={} nodeCount={} targetNode={}",
                jobTrace, flowId, flow.getName(), mode, ordered.size(), targetNodeKey);
        Map<String, EtlFlowNode> nodeMap = nodes.stream()
                .collect(Collectors.toMap(EtlFlowNode::getNodeKey, n -> n, (a, b) -> a));
        Map<String, String> nodeOutputTables = new HashMap<>();
        boolean failed = false;
        String failedNodeKey = null;
        String skipReason = "前置节点失败，跳过后续节点";
        List<EtlFlowNode> orderedForEvent = ordered;

        try {
            for (EtlFlowNode node : ordered) {
                if (cancellationRegistry.isCancelled(job.getId())) {
                    job.setStatus(JobRunStatus.CANCELLED.name());
                    job.setErrorMsg("job cancelled");
                    break;
                }
                if (failed) {
                    log.info("[{}] node skip key={} reason={}", jobTrace, node.getNodeKey(), skipReason);
                    createSkippedNodeRun(job.getId(), node, skipReason);
                    continue;
                }
                EtlNodeRun nodeRun = createNodeRun(job.getId(), node);
                EtlNodeType nodeType = EtlNodeType.from(node.getNodeType());
                String nodeTrace = jobTrace + " node=" + node.getNodeKey();
                long nodeStart = System.nanoTime();
                StepTimings.logStep(log, nodeTrace, "node_start", nodeStart, "type=" + nodeType);

                try {
                    String storageKey = tempStore.buildKey(job.getId(), node.getId());
                    long loadStart = System.nanoTime();
                    loadInputData(node, edges, nodeMap, nodeOutputTables, job.getId(), storageKey, mode);
                    long loadMs = (System.nanoTime() - loadStart) / 1_000_000L;
                    StepTimings.logStep(log, nodeTrace, "load_input", loadStart);
                    nodeRun.setInputSchema(schemaJson(storageKey));

                    List<Long> inputDatasetIds = resolveInputDatasetIds(node, edges, nodeMap);
                    String inputContextDesc = buildInputContextDesc(
                            node, edges, nodeMap, job.getId(), nodeOutputTables, storageKey, inputDatasetIds);

                    String sessionId = resolveHarnessSessionId(flow, job);

                    long normalizeMs = 0;
                    long executeMs = 0;
                    String transformMode = "passthrough";
                    long transformStart = System.nanoTime();
                    String agentResult;
                    if (nodeType == EtlNodeType.INPUT) {
                        agentResult = "input datasets loaded";
                        transformMode = "input";
                    } else if (nodeType == EtlNodeType.OUTPUT) {
                        agentResult = "output sink";
                        transformMode = "output";
                    } else if (nodeType.isTransform()) {
                        long structStart = System.nanoTime();
                        if (shouldPassthroughAskWarehouseTransform(flow, node, nodeType)) {
                            executeMs = (System.nanoTime() - structStart) / 1_000_000L;
                            transformMode = "passthrough";
                            agentResult = "问数建仓分层登记：透传上游数据（未调用 LLM）";
                            StepTimings.logStep(log, nodeTrace, "transform_passthrough", structStart);
                        } else if (EtlStructuredTransformApplier.applyIfStructured(
                                nodeType, node.getNodeConfigJson(), tempStore, storageKey,
                                job.getId(), nodeMap, node)) {
                            executeMs = (System.nanoTime() - structStart) / 1_000_000L;
                            transformMode = "structured";
                            agentResult = "structured transform applied (no LLM)";
                            String structuredSummary = EtlNodePromptComposer.formatStructured(
                                    nodeType, node.getNodeConfigJson());
                            nodeRun.setNormalizedQuery(objectMapper.writeValueAsString(Map.of(
                                    "canonicalQuery", structuredSummary,
                                    "clarifiedIntent", "结构化本地直算",
                                    "structured", true)));
                            StepTimings.logStep(log, nodeTrace, "transform_structured",
                                    structStart, "ms=" + executeMs);
                        } else if (etlProperties.isAllowRuntimeAgentTransform()) {
                            transformMode = "agent";
                            String rawPrompt = EtlNodePromptComposer.compose(
                                    nodeType, node.getNodeConfigJson(), node.getPrompt());
                            long normStart = System.nanoTime();
                            NormalizedQueryResult normalized = queryClarifyNormalizeAgent.normalize(
                                    rawPrompt, nodeRun.getInputSchema(), inputContextDesc, inputDatasetIds,
                                    flowId, node.getId(), sessionId);
                            normalizeMs = (System.nanoTime() - normStart) / 1_000_000L;
                            StepTimings.logStep(log, nodeTrace, "normalize", normStart);
                            nodeRun.setNormalizedQuery(objectMapper.writeValueAsString(normalized));
                            log.info("[{}] normalized intent: {}", nodeTrace, normalized.getCanonicalQuery());
                            long execStart = System.nanoTime();
                            agentResult = etlCleanAgent.executeNode(
                                    normalized.getCanonicalQuery(), nodeRun.getInputSchema(), inputContextDesc,
                                    inputDatasetIds, storageKey, flowId, node.getId(), sessionId);
                            executeMs = (System.nanoTime() - execStart) / 1_000_000L;
                            StepTimings.logStep(log, nodeTrace, "execute_agent", execStart);
                        } else {
                            throw new BizException(structuredTransformRequiredMessage(node));
                        }
                    } else {
                        throw new BizException("unsupported node type: " + node.getNodeType());
                    }
                    StepTimings.logStep(log, nodeTrace, "transform", transformStart, "mode=" + transformMode);

                    NodeTempDatasetStore.TempDataset output = tempStore.get(storageKey);
                    if (output == null) {
                        throw new BizException("node produced no output");
                    }
                    List<ColumnSchema> persistColumns = resolvePersistColumns(output, nodeRun);
                    if ((output.getColumns() == null || output.getColumns().isEmpty()) && !persistColumns.isEmpty()) {
                        tempStore.save(storageKey, persistColumns, output.getRows());
                        output = tempStore.get(storageKey);
                    }
                    nodeRun.setOutputSchema(schemaJson(storageKey));
                    nodeRun.setRowCount((long) output.getRows().size());
                    nodeRun.setStatus(JobRunStatus.SUCCESS.name());
                    nodeRun.setFinishedAt(LocalDateTime.now());

                    long persistStart = System.nanoTime();
                    String warehouseTable;
                    if (mode == RunMode.NODE_RERUN) {
                        warehouseTable = etlNodeWarehouseService.resolveNodePersistTable(
                                flow.getId(), node.getId(), node.getNodeKey());
                        etlNodeWarehouseService.replaceNodeTable(
                                warehouseTable, persistColumns, output.getRows());
                    } else {
                        warehouseTable = etlNodeWarehouseService.writeNodeOutput(
                                flow.getId(), job.getId(), node.getId(), persistColumns, output.getRows());
                    }
                    persistNodeDataset(job.getId(), node.getId(), storageKey, warehouseTable, output);
                    schemaVectorService.reindexEtlNode(
                            flow.getId(), job.getId(), node.getId(), node.getNodeKey(),
                            warehouseTable, persistColumns);
                    if (mode == RunMode.NODE_RERUN || mode == RunMode.PREVIEW || mode == RunMode.FULL) {
                        etlNodeDatasetRegistrar.registerNodeSnapshot(
                                flow.getId(), flow.getName(), node.getNodeKey(), node.getNodeName(),
                                warehouseTable, persistColumns, output.getRows().size(), inputDatasetIds);
                    }
                    boolean registerLayer = nodeType == EtlNodeType.OUTPUT && mode == RunMode.FULL;
                    if (registerLayer) {
                        DsDataset registered = layerDatasetRegistrar.registerNodeOutput(
                                node.getTargetLayer(),
                                node.getOutputDatasetCode(),
                                warehouseTable,
                                persistColumns,
                                output.getRows().size(),
                                inputDatasetIds,
                                flow.getId(),
                                node.getNodeKey(),
                                node.getNodeName());
                        if (registered != null) {
                            node.setOutputDatasetId(registered.getId());
                            node.setUpdatedAt(LocalDateTime.now());
                            nodeMapper.updateById(node);
                            if (nodeType == EtlNodeType.OUTPUT) {
                                flow.setOutputDatasetId(registered.getId());
                                flow.setUpdatedAt(LocalDateTime.now());
                                flowMapper.updateById(flow);
                            }
                        }
                    }
                    nodeOutputTables.put(node.getNodeKey(), warehouseTable);
                    long persistMs = (System.nanoTime() - persistStart) / 1_000_000L;
                    long nodeMs = (System.nanoTime() - nodeStart) / 1_000_000L;
                    StepTimings.logStep(log, nodeTrace, "persist", persistStart,
                            "table=" + warehouseTable + " rows=" + output.getRows().size());
                    String timingBlock = StepTimings.nodeTimingBlock(
                            loadMs, normalizeMs, executeMs, persistMs, nodeMs, transformMode);
                    nodeRun.setRunLog(truncateLog(joinRunLog(agentResult, timingBlock)));
                    nodeRunMapper.updateById(nodeRun);
                    StepTimings.logStep(log, nodeTrace, "node_done", nodeStart,
                            "rows=" + output.getRows().size() + " transformMode=" + transformMode
                                    + " load=" + loadMs + "ms normalize=" + normalizeMs + "ms execute=" + executeMs
                                    + "ms persist=" + persistMs + "ms total=" + nodeMs + "ms");
                } catch (Exception e) {
                    failed = true;
                    failedNodeKey = node.getNodeKey();
                    skipReason = "节点 " + node.getNodeKey() + " 失败，跳过后续节点";
                    long failedMs = (System.nanoTime() - nodeStart) / 1_000_000L;
                    nodeRun.setStatus(JobRunStatus.FAILED.name());
                    nodeRun.setErrorLog(e.getMessage());
                    nodeRun.setRunLog(truncateLog("失败耗时: "
                            + String.format(Locale.ROOT, "%.3fs", failedMs / 1000.0) + "\n" + e.getMessage()));
                    nodeRun.setFinishedAt(LocalDateTime.now());
                    nodeRunMapper.updateById(nodeRun);
                    job.setErrorMsg("Node " + node.getNodeKey() + " failed: " + formatNodeFailure(e));
                    log.error("[{}] node failed duration={} error={}", nodeTrace,
                            StepTimings.formatSec(failedMs / 1000.0), e.getMessage(), e);
                }
            }

            if (JobRunStatus.CANCELLED.name().equals(job.getStatus())) {
                // keep cancelled status
            } else if (failed) {
                job.setStatus(JobRunStatus.FAILED.name());
            } else {
                try {
                    if (mode == RunMode.FULL && flow.getOutputDatasetId() != null) {
                        persistFlowOutput(flow, ordered, nodeOutputTables);
                    }
                    job.setStatus(JobRunStatus.SUCCESS.name());
                } catch (Exception e) {
                    job.setStatus(JobRunStatus.FAILED.name());
                    job.setErrorMsg("persist warehouse output failed: " + e.getMessage());
                    log.error("Persist flow output failed", e);
                }
            }
        } finally {
            job.setFinishedAt(LocalDateTime.now());
            jobRunMapper.updateById(job);
            tempStore.clearRun(job.getId());
            cancellationRegistry.clear(job.getId());
            StepTimings.logStep(log, jobTrace, "job_finish", jobStartNanos,
                    "status=" + job.getStatus() + (job.getErrorMsg() != null ? " error=" + job.getErrorMsg() : ""));
            publishRunCompletedIfNeeded(flowId, flow, mode, job, orderedForEvent, failedNodeKey);
        }
        return job;
    }

    private static String resolveHarnessSessionId(EtlFlow flow, EtlJobRun job) {
        if (flow != null && StringUtils.hasText(flow.getChatSessionKey())) {
            return flow.getChatSessionKey().trim();
        }
        return "run-" + job.getId();
    }

    private void publishRunCompletedIfNeeded(Long flowId, EtlFlow flow, RunMode mode, EtlJobRun job,
                                             List<EtlFlowNode> ordered, String failedNodeKey) {
        if (mode != RunMode.FULL || flow.getSourceSessionKey() == null || flow.getSourceSessionKey().isBlank()) {
            return;
        }
        boolean ok = JobRunStatus.SUCCESS.name().equals(job.getStatus());
        Long outputDatasetId = resolveOutputDatasetId(ordered, flow);
        ProjectContext projectContext = ProjectContextHolder.get();
        if (projectContext == null && flow.getProjectId() != null) {
            projectContext = new ProjectContext(flow.getProjectId(), null);
        }
        eventPublisher.publishEvent(new EtlFlowRunCompletedEvent(
                this, job.getId(), flowId, flow.getSourceSessionKey(),
                outputDatasetId, mode, ok, job.getErrorMsg(), failedNodeKey, projectContext));
    }

    private Long resolveOutputDatasetId(List<EtlFlowNode> ordered, EtlFlow flow) {
        if (ordered != null) {
            for (int i = ordered.size() - 1; i >= 0; i--) {
                EtlFlowNode node = ordered.get(i);
                if (EtlNodeType.OUTPUT.name().equalsIgnoreCase(node.getNodeType())
                        && node.getOutputDatasetId() != null) {
                    return node.getOutputDatasetId();
                }
            }
            for (int i = ordered.size() - 1; i >= 0; i--) {
                EtlFlowNode node = ordered.get(i);
                if (node.getOutputDatasetId() != null) {
                    return node.getOutputDatasetId();
                }
            }
        }
        return flow.getOutputDatasetId();
    }

    /**
     * 创建并持久化新的作业运行记录。
     *
     * @param flowId    流程 ID
     * @param mode      运行模式
     * @param triggerBy 触发者标识
     * @return 新建的作业运行实体
     */
    private EtlJobRun createJob(Long flowId, RunMode mode, String triggerBy) {
        EtlJobRun job = new EtlJobRun();
        job.setFlowId(flowId);
        job.setRunMode(mode.name());
        job.setStatus(JobRunStatus.RUNNING.name());
        job.setTriggerBy(triggerBy);
        job.setStartedAt(LocalDateTime.now());
        job.setCreatedAt(LocalDateTime.now());
        jobRunMapper.insert(job);
        return job;
    }

    /**
     * 创建并持久化节点运行记录。
     *
     * @param jobRunId 作业运行 ID
     * @param node     流程节点
     * @return 新建的节点运行实体
     */
    private EtlNodeRun createNodeRun(Long jobRunId, EtlFlowNode node) {
        EtlNodeRun nodeRun = new EtlNodeRun();
        nodeRun.setJobRunId(jobRunId);
        nodeRun.setNodeId(node.getId());
        nodeRun.setNodeKey(node.getNodeKey());
        nodeRun.setStatus(JobRunStatus.RUNNING.name());
        nodeRun.setStartedAt(LocalDateTime.now());
        nodeRunMapper.insert(nodeRun);
        return nodeRun;
    }

    /**
     * 加载节点输入数据到临时存储，优先从上游节点，否则从数据集引用。
     *
     * @param node              当前节点
     * @param edges             流程边列表
     * @param nodeMap           节点键到节点的映射
     * @param nodeOutputTables  已执行节点的数仓输出表映射
     * @param jobRunId          作业运行 ID
     * @param storageKey        当前节点存储键
     * @param mode              运行模式
     */
    private void loadInputData(EtlFlowNode node, List<EtlFlowEdge> edges, Map<String, EtlFlowNode> nodeMap,
                               Map<String, String> nodeOutputTables, Long jobRunId, String storageKey, RunMode mode) {
        int limit = mode == RunMode.PREVIEW ? etlProperties.getPreviewMaxRows() : Integer.MAX_VALUE;
        EtlNodeType nodeType = EtlNodeType.from(node.getNodeType());
        List<EtlFlowEdge> upstreamEdges = edges.stream()
                .filter(e -> e.getToNodeKey().equals(node.getNodeKey()))
                .toList();
        if (nodeType == EtlNodeType.OUTPUT && upstreamEdges.isEmpty()) {
            throw new BizException("output node has no upstream: " + node.getNodeKey());
        }
        if (nodeType == EtlNodeType.INPUT) {
            loadFromDatasets(node, storageKey, mode, limit);
            return;
        }
        if (!upstreamEdges.isEmpty()) {
            loadFromUpstream(upstreamEdges, nodeOutputTables, nodeMap, jobRunId, storageKey, limit);
            return;
        }
        loadFromDatasets(node, storageKey, mode, limit);
    }

    private void loadFromDatasets(EtlFlowNode node, String storageKey, RunMode mode, int limit) {
        List<Long> datasetIds = parseDatasetRefs(node.getInputDatasetRefs());
        if (datasetIds.isEmpty()) {
            throw new BizException("node has no input dataset: " + node.getNodeKey());
        }
        QueryResult qr = mode == RunMode.FULL
                ? datasetService.loadFullDataset(datasetIds.getFirst())
                : datasetService.previewDataset(datasetIds.getFirst(), limit);
        tempStore.save(storageKey, qr.getColumns(), trimRows(qr.getRows(), limit));
        if (datasetIds.size() > 1) {
            for (int i = 1; i < datasetIds.size(); i++) {
                Long datasetId = datasetIds.get(i);
                QueryResult extra = mode == RunMode.FULL
                        ? datasetService.loadFullDataset(datasetId)
                        : datasetService.previewDataset(datasetId, limit);
                String extraKey = storageKey + ":ds:" + datasetId;
                tempStore.save(extraKey, extra.getColumns(), trimRows(extra.getRows(), limit));
            }
        }
    }

    /**
     * 从上游节点的数仓输出表加载数据到临时存储。
     *
     * @param upstreamEdges     上游边列表
     * @param nodeOutputTables  已执行节点的数仓输出表映射
     * @param nodeMap           节点键到节点的映射
     * @param jobRunId          作业运行 ID
     * @param storageKey        主输入存储键
     * @param limit             最大加载行数
     */
    private void loadFromUpstream(List<EtlFlowEdge> upstreamEdges, Map<String, String> nodeOutputTables,
                                  Map<String, EtlFlowNode> nodeMap, Long jobRunId, String storageKey, int limit) {
        for (int i = 0; i < upstreamEdges.size(); i++) {
            EtlFlowEdge edge = upstreamEdges.get(i);
            String warehouseTable = nodeOutputTables.get(edge.getFromNodeKey());
            if (warehouseTable == null) {
                throw new BizException("upstream warehouse table missing: " + edge.getFromNodeKey());
            }
            EtlFlowNode upstreamNode = nodeMap.get(edge.getFromNodeKey());
            if (upstreamNode == null) {
                throw new BizException("upstream node not found: " + edge.getFromNodeKey());
            }
            QueryResult upstreamData = etlNodeWarehouseService.loadNodeOutput(warehouseTable, limit);
            String targetKey = i == 0 ? storageKey : tempStore.buildKey(jobRunId, upstreamNode.getId());
            tempStore.save(targetKey, upstreamData.getColumns(), trimRows(upstreamData.getRows(), limit));
        }
    }

    private List<Long> resolveInputDatasetIds(EtlFlowNode node, List<EtlFlowEdge> edges, Map<String, EtlFlowNode> nodeMap) {
        Set<String> visited = new HashSet<>();
        return collectInputDatasetIds(node, edges, nodeMap, visited);
    }

    private List<Long> collectInputDatasetIds(EtlFlowNode node, List<EtlFlowEdge> edges, Map<String, EtlFlowNode> nodeMap,
                                              Set<String> visited) {
        if (EtlNodeType.INPUT.name().equalsIgnoreCase(node.getNodeType())) {
            return parseDatasetRefs(node.getInputDatasetRefs());
        }
        List<EtlFlowEdge> upstreamEdges = edges.stream()
                .filter(e -> e.getToNodeKey().equals(node.getNodeKey()))
                .toList();
        if (upstreamEdges.isEmpty()) {
            return parseDatasetRefs(node.getInputDatasetRefs());
        }
        List<Long> datasetIds = new ArrayList<>();
        for (EtlFlowEdge edge : upstreamEdges) {
            EtlFlowNode upstream = nodeMap.get(edge.getFromNodeKey());
            if (upstream != null && visited.add(upstream.getNodeKey())) {
                datasetIds.addAll(collectInputDatasetIds(upstream, edges, nodeMap, visited));
            }
        }
        return datasetIds.stream().distinct().toList();
    }

    /**
     * 构建节点输入上下文的 JSON 描述，供 Agent 使用。
     *
     * @param node              当前节点
     * @param edges             流程边列表
     * @param nodeMap           节点键到节点的映射
     * @param jobRunId          作业运行 ID
     * @param nodeOutputTables  已执行节点的数仓输出表映射
     * @param storageKey        主输入存储键
     * @param inputDatasetIds   输入数据集 ID 列表
     * @return 输入上下文 JSON 字符串
     */
    private String buildInputContextDesc(EtlFlowNode node, List<EtlFlowEdge> edges, Map<String, EtlFlowNode> nodeMap,
                                         Long jobRunId, Map<String, String> nodeOutputTables, String storageKey,
                                         List<Long> inputDatasetIds) throws JsonProcessingException {
        List<Map<String, Object>> inputs = new ArrayList<>();
        List<EtlFlowEdge> upstreamEdges = edges.stream()
                .filter(e -> e.getToNodeKey().equals(node.getNodeKey()))
                .toList();
        if (!upstreamEdges.isEmpty()) {
            for (int i = 0; i < upstreamEdges.size(); i++) {
                EtlFlowEdge edge = upstreamEdges.get(i);
                EtlFlowNode upstream = nodeMap.get(edge.getFromNodeKey());
                String key = i == 0 ? storageKey : tempStore.buildKey(jobRunId, upstream.getId());
                appendInputDescriptor(inputs, key, i == 0, edge.getFromNodeKey(),
                        nodeOutputTables.get(edge.getFromNodeKey()), tempStore.get(key));
            }
        } else {
            List<Long> datasetIds = parseDatasetRefs(node.getInputDatasetRefs());
            for (int i = 0; i < datasetIds.size(); i++) {
                Long datasetId = datasetIds.get(i);
                String key = i == 0 ? storageKey : storageKey + ":ds:" + datasetId;
                NodeTempDatasetStore.TempDataset ds = tempStore.get(key);
                DsDataset dataset = datasetService.getById(datasetId);
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("storageKey", key);
                item.put("primary", i == 0);
                item.put("datasetId", datasetId);
                item.put("datasetCode", dataset != null ? dataset.getCode() : null);
                item.put("warehouseTable", dataset != null ? dataset.getStorageRef() : null);
                item.put("columns", ds != null
                        ? ds.getColumns().stream().map(ColumnSchema::getName).toList() : List.of());
                item.put("rowCount", ds != null ? ds.getRows().size() : 0);
                inputs.add(item);
            }
        }
        if (inputs.isEmpty()) {
            appendInputDescriptor(inputs, storageKey, true, node.getNodeKey(), null, tempStore.get(storageKey));
        }
        return objectMapper.writeValueAsString(inputs);
    }

    /**
     * 向输入描述列表追加单个数据集的元信息。
     *
     * @param inputs         输入描述列表
     * @param storageKey     存储键
     * @param primary        是否为主输入
     * @param nodeKey        节点键
     * @param warehouseTable 数仓表名
     * @param dataset        临时数据集
     */
    private void appendInputDescriptor(List<Map<String, Object>> inputs, String storageKey, boolean primary,
                                       String nodeKey, String warehouseTable,
                                       NodeTempDatasetStore.TempDataset dataset) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("storageKey", storageKey);
        item.put("primary", primary);
        item.put("nodeKey", nodeKey);
        item.put("warehouseTable", warehouseTable);
        item.put("columns", dataset != null
                ? dataset.getColumns().stream().map(ColumnSchema::getName).toList() : List.of());
        item.put("rowCount", dataset != null ? dataset.getRows().size() : 0);
        inputs.add(item);
    }

    /**
     * 按限制截断行数据列表。
     *
     * @param rows  原始行数据
     * @param limit 最大行数
     * @return 截断后的行数据列表
     */
    private List<Map<String, Object>> trimRows(List<Map<String, Object>> rows, int limit) {
        if (limit > 0 && limit != Integer.MAX_VALUE && rows.size() > limit) {
            return rows.subList(0, limit);
        }
        return rows;
    }

    /**
     * 解析节点的 inputDatasetRefs 字符串为数据集 ID 列表。
     *
     * @param refs JSON 数组或逗号分隔的 ID 字符串
     * @return 数据集 ID 列表
     */
    private List<Long> parseDatasetRefs(String refs) {
        if (refs == null || refs.isBlank()) {
            return List.of();
        }
        try {
            return Arrays.stream(refs.replace("[", "").replace("]", "").split(","))
                    .map(String::trim)
                    .filter(s -> !s.isBlank())
                    .map(Long::valueOf)
                    .collect(Collectors.toList());
        } catch (NumberFormatException e) {
            throw new BizException("invalid inputDatasetRefs: " + refs);
        }
    }

    /**
     * 将流程最后一节点的输出写入流程输出数据集并重建索引。
     *
     * @param flow              流程实体
     * @param ordered           拓扑排序后的节点列表
     * @param nodeOutputTables  节点数仓输出表映射
     */
    private void persistFlowOutput(EtlFlow flow, List<EtlFlowNode> ordered, Map<String, String> nodeOutputTables) {
        if (ordered.isEmpty()) {
            return;
        }
        EtlFlowNode lastNode = ordered.get(ordered.size() - 1);
        String warehouseTable = nodeOutputTables.get(lastNode.getNodeKey());
        if (warehouseTable == null) {
            throw new BizException("flow output warehouse table is empty");
        }
        QueryResult output = etlNodeWarehouseService.loadFull(warehouseTable);
        datasetService.writeToWarehouse(flow.getOutputDatasetId(), output.getColumns(), output.getRows());
        schemaVectorService.reindexDataset(flow.getOutputDatasetId());
        log.info("Flow {} output copied from {} to dataset {}", flow.getId(), warehouseTable, flow.getOutputDatasetId());
    }

    /**
     * 持久化节点输出数据集元信息到数据库。
     *
     * @param jobRunId       作业运行 ID
     * @param nodeId         节点 ID
     * @param storageKey     临时存储键
     * @param warehouseTable 数仓输出表名
     * @param output         节点输出临时数据集
     */
    private void persistNodeDataset(Long jobRunId, Long nodeId, String storageKey, String warehouseTable,
                                    NodeTempDatasetStore.TempDataset output) throws JsonProcessingException {
        EtlNodeDataset nd = new EtlNodeDataset();
        nd.setJobRunId(jobRunId);
        nd.setNodeId(nodeId);
        nd.setStorageKey(storageKey);
        nd.setWarehouseTable(warehouseTable);
        nd.setSchemaJson(objectMapper.writeValueAsString(
                output.getColumns().stream().map(ColumnSchema::getName).toList()));
        int sampleSize = Math.min(10, output.getRows().size());
        nd.setSampleJson(sampleSize > 0
                ? objectMapper.writeValueAsString(output.getRows().subList(0, sampleSize))
                : "[]");
        nd.setRowCount((long) output.getRows().size());
        nd.setCreatedAt(LocalDateTime.now());
        nodeDatasetMapper.insert(nd);
    }

    /**
     * 创建状态为 SKIPPED 的节点运行记录。
     *
     * @param jobRunId 作业运行 ID
     * @param node     被跳过的节点
     */
    private void createSkippedNodeRun(Long jobRunId, EtlFlowNode node, String reason) {
        EtlNodeRun nodeRun = new EtlNodeRun();
        nodeRun.setJobRunId(jobRunId);
        nodeRun.setNodeId(node.getId());
        nodeRun.setNodeKey(node.getNodeKey());
        nodeRun.setStatus(JobRunStatus.SKIPPED.name());
        nodeRun.setRunLog(truncateLog(reason));
        nodeRun.setFinishedAt(LocalDateTime.now());
        nodeRunMapper.insert(nodeRun);
    }

    private static String joinRunLog(String agentResult, String timingBlock) {
        if (timingBlock == null || timingBlock.isBlank()) {
            return agentResult;
        }
        if (agentResult == null || agentResult.isBlank()) {
            return timingBlock;
        }
        return agentResult.trim() + "\n\n" + timingBlock;
    }

    private static String truncateLog(String text) {
        if (text == null) {
            return null;
        }
        return text.length() > 4000 ? text.substring(0, 3999) + "..." : text;
    }

    /**
     * 将临时数据集的列 schema 序列化为 JSON 字符串。
     *
     * @param storageKey 存储键
     * @return 列 schema JSON，数据集不存在时返回 "[]"
     */
    private String schemaJson(String storageKey) throws JsonProcessingException {
        NodeTempDatasetStore.TempDataset ds = tempStore.get(storageKey);
        if (ds == null) {
            return "[]";
        }
        return objectMapper.writeValueAsString(ds.getColumns());
    }

    /**
     * 过滤为 0 行时仍落空表：列结构优先用当前输出，否则回退到节点输入 schema。
     */
    private List<ColumnSchema> resolvePersistColumns(NodeTempDatasetStore.TempDataset output, EtlNodeRun nodeRun) {
        if (output.getColumns() != null && !output.getColumns().isEmpty()) {
            return output.getColumns();
        }
        if (output.getRows() != null && !output.getRows().isEmpty()) {
            List<ColumnSchema> inferred = new ArrayList<>();
            for (String key : output.getRows().getFirst().keySet()) {
                inferred.add(ColumnSchema.builder().name(key).type("STRING").nullable(true).build());
            }
            return inferred;
        }
        try {
            String json = nodeRun.getInputSchema();
            if (StringUtils.hasText(json) && !"[]".equals(json.trim())) {
                List<ColumnSchema> fromInput = objectMapper.readValue(json, new TypeReference<>() {
                });
                if (fromInput != null && !fromInput.isEmpty()) {
                    return fromInput;
                }
            }
        } catch (Exception e) {
            log.warn("resolvePersistColumns: input schema parse failed: {}", e.getMessage());
        }
        throw new BizException("columns required");
    }

    private static String structuredTransformRequiredMessage(EtlFlowNode node) {
        String label = StringUtils.hasText(node.getNodeName()) ? node.getNodeName() : node.getNodeKey();
        return "节点「" + label + "」缺少可执行的结构化配置：请在画布表单中补全 nodeConfig（或由构图 AI 生成），"
                + "运行期不再逐节点调用 LLM。若确需旧版 Agent 执行，可设置 wisedata.etl.allow-runtime-agent-transform=true";
    }

    private boolean shouldPassthroughAskWarehouseTransform(EtlFlow flow, EtlFlowNode node, EtlNodeType nodeType) {
        if (!etlProperties.isPassthroughAskWarehouseTransformNodes() || !nodeType.isTransform()) {
            return false;
        }
        boolean fromAskWarehouse = StringUtils.hasText(flow.getSourceSessionKey())
                || (flow.getName() != null && flow.getName().startsWith("问数建仓"));
        if (!fromAskWarehouse) {
            return false;
        }
        String config = node.getNodeConfigJson();
        return config == null || config.isBlank() || "{}".equals(config.trim());
    }

    private static String formatNodeFailure(Exception e) {
        if (e == null) {
            return "unknown error";
        }
        String msg = e.getMessage();
        if (msg != null && !msg.isBlank()) {
            return msg;
        }
        return e.getClass().getSimpleName();
    }

    /**
     * 对 DAG 节点进行拓扑排序，可选限定到目标节点及其上游。
     *
     * @param nodes         节点列表
     * @param edges         边列表
     * @param targetNodeKey 目标节点键，null 表示排序全部节点
     * @return 拓扑排序后的节点列表
     */
    private List<EtlFlowNode> topologicalSort(List<EtlFlowNode> nodes, List<EtlFlowEdge> edges, String targetNodeKey) {
        Map<String, EtlFlowNode> nodeMap = nodes.stream()
                .collect(Collectors.toMap(EtlFlowNode::getNodeKey, n -> n, (a, b) -> a));
        Map<String, Integer> indegree = new HashMap<>();
        Map<String, List<String>> graph = new HashMap<>();
        for (EtlFlowNode n : nodes) {
            indegree.put(n.getNodeKey(), 0);
            graph.put(n.getNodeKey(), new ArrayList<>());
        }
        for (EtlFlowEdge e : edges) {
            if (!graph.containsKey(e.getFromNodeKey()) || !graph.containsKey(e.getToNodeKey())) {
                throw new BizException("edge references unknown node: " + e.getFromNodeKey() + " -> " + e.getToNodeKey());
            }
            graph.get(e.getFromNodeKey()).add(e.getToNodeKey());
            indegree.merge(e.getToNodeKey(), 1, Integer::sum);
        }
        Set<String> allowed = null;
        if (targetNodeKey != null) {
            allowed = upstreamClosure(targetNodeKey, edges);
            allowed.add(targetNodeKey);
        }
        Queue<String> queue = new LinkedList<>();
        for (Map.Entry<String, Integer> entry : indegree.entrySet()) {
            if (entry.getValue() == 0 && (allowed == null || allowed.contains(entry.getKey()))) {
                queue.add(entry.getKey());
            }
        }
        List<EtlFlowNode> ordered = new ArrayList<>();
        while (!queue.isEmpty()) {
            String key = queue.poll();
            if (allowed == null || allowed.contains(key)) {
                ordered.add(nodeMap.get(key));
            }
            for (String next : graph.getOrDefault(key, List.of())) {
                indegree.merge(next, -1, Integer::sum);
                if (indegree.get(next) == 0) {
                    queue.add(next);
                }
            }
        }
        if (ordered.size() != (allowed != null ? allowed.size() : nodes.size())) {
            throw new BizException("DAG has cycle or invalid nodes");
        }
        return ordered;
    }

    /**
     * 计算目标节点的所有上游节点键集合。
     *
     * @param targetNodeKey 目标节点键
     * @param edges         边列表
     * @return 上游节点键集合（不含目标节点本身）
     */
    private Set<String> upstreamClosure(String targetNodeKey, List<EtlFlowEdge> edges) {
        Set<String> result = new HashSet<>();
        Deque<String> stack = new ArrayDeque<>();
        stack.push(targetNodeKey);
        while (!stack.isEmpty()) {
            String current = stack.pop();
            for (EtlFlowEdge e : edges) {
                if (e.getToNodeKey().equals(current) && result.add(e.getFromNodeKey())) {
                    stack.push(e.getFromNodeKey());
                }
            }
        }
        return result;
    }
}
