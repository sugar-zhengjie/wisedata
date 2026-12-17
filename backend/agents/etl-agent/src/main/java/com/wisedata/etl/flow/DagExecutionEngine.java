package com.wisedata.etl.flow;

import com.wisedata.common.enums.EtlNodeType;
import com.wisedata.common.event.EtlFlowRunCompletedEvent;
import com.wisedata.common.enums.JobRunStatus;
import com.wisedata.common.enums.RunMode;
import com.wisedata.common.exception.BizException;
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
     * æææé¡ºåºæ§è¡ DAG æµç¨ï¼éèç¹è¿è¡ Agent å¹¶æä¹åè¾åºã
     *
     * @param flowId        æµç¨ ID
     * @param mode          è¿è¡æ¨¡å¼ï¼å¨é/é¢è§ï¼
     * @param triggerBy     è§¦åèæ è¯
     * @param targetNodeKey ç®æ èç¹é®ï¼é null æ¶ä»æ§è¡è¯¥èç¹åå¶ä¸æ¸¸
     * @return ä½ä¸è¿è¡è®°å½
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
        Map<String, EtlFlowNode> nodeMap = nodes.stream()
                .collect(Collectors.toMap(EtlFlowNode::getNodeKey, n -> n, (a, b) -> a));
        Map<String, String> nodeOutputTables = new HashMap<>();
        boolean failed = false;
        String failedNodeKey = null;
        String skipReason = "æ¶å©ç¶éºåå£éµÑîæ¾¶è¾«è§¦éå±¾æ¹­æ©æ¯î";
        List<EtlFlowNode> orderedForEvent = ordered;

        try {
            for (EtlFlowNode node : ordered) {
                if (cancellationRegistry.isCancelled(job.getId())) {
                    job.setStatus(JobRunStatus.CANCELLED.name());
                    job.setErrorMsg("job cancelled");
                    break;
                }
                if (failed) {
                    createSkippedNodeRun(job.getId(), node, skipReason);
                    continue;
                }
                EtlNodeRun nodeRun = createNodeRun(job.getId(), node);

                try {
                    String storageKey = tempStore.buildKey(job.getId(), node.getId());
                    loadInputData(node, edges, nodeMap, nodeOutputTables, job.getId(), storageKey, mode);
                    nodeRun.setInputSchema(schemaJson(storageKey));

                    List<Long> inputDatasetIds = resolveInputDatasetIds(node, edges, nodeMap);
                    String inputContextDesc = buildInputContextDesc(
                            node, edges, nodeMap, job.getId(), nodeOutputTables, storageKey, inputDatasetIds);

                    EtlNodeType nodeType = EtlNodeType.from(node.getNodeType());
                    String sessionId = resolveHarnessSessionId(flow, job);

                    String agentResult;
                    if (nodeType == EtlNodeType.INPUT) {
                        agentResult = "input datasets loaded";
                    } else if (nodeType == EtlNodeType.OUTPUT) {
                        agentResult = "output sink";
                    } else if (nodeType.isTransform()) {
                        if (EtlStructuredTransformApplier.applyIfStructured(
                                nodeType, node.getNodeConfigJson(), tempStore, storageKey)) {
                            agentResult = "structured transform applied";
                        } else {
                            String rawPrompt = EtlNodePromptComposer.compose(
                                    nodeType, node.getNodeConfigJson(), node.getPrompt());
                            NormalizedQueryResult normalized = queryClarifyNormalizeAgent.normalize(
                                    rawPrompt, nodeRun.getInputSchema(), inputContextDesc, inputDatasetIds,
                                    flowId, node.getId(), sessionId);
                            nodeRun.setNormalizedQuery(objectMapper.writeValueAsString(normalized));
                            log.info("Node {} ({}) normalized: {}", node.getNodeKey(), nodeType, normalized.getCanonicalQuery());
                            agentResult = etlCleanAgent.executeNode(
                                    normalized.getCanonicalQuery(), nodeRun.getInputSchema(), inputContextDesc,
                                    inputDatasetIds, storageKey, flowId, node.getId(), sessionId);
                        }
                    } else {
                        throw new BizException("unsupported node type: " + node.getNodeType());
                    }

                    NodeTempDatasetStore.TempDataset output = tempStore.get(storageKey);
                    if (output == null) {
                        throw new BizException("node produced no output");
                    }
                    nodeRun.setOutputSchema(schemaJson(storageKey));
                    nodeRun.setRowCount((long) output.getRows().size());
                    nodeRun.setStatus(JobRunStatus.SUCCESS.name());
                    nodeRun.setRunLog(truncateLog(agentResult));
                    nodeRun.setFinishedAt(LocalDateTime.now());
                    nodeRunMapper.updateById(nodeRun);

                    String warehouseTable;
                    if (mode == RunMode.NODE_RERUN) {
                        warehouseTable = etlNodeWarehouseService.resolveNodePersistTable(
                                flow.getId(), node.getId(), node.getNodeKey());
                        etlNodeWarehouseService.replaceNodeTable(
                                warehouseTable, output.getColumns(), output.getRows());
                    } else {
                        warehouseTable = etlNodeWarehouseService.writeNodeOutput(
                                flow.getId(), job.getId(), node.getId(), output.getColumns(), output.getRows());
                    }
                    persistNodeDataset(job.getId(), node.getId(), storageKey, warehouseTable, output);
                    schemaVectorService.reindexEtlNode(
                            flow.getId(), job.getId(), node.getId(), node.getNodeKey(),
                            warehouseTable, output.getColumns());
                    if (mode == RunMode.NODE_RERUN || mode == RunMode.PREVIEW || mode == RunMode.FULL) {
                        etlNodeDatasetRegistrar.registerNodeSnapshot(
                                flow.getId(), flow.getName(), node.getNodeKey(), node.getNodeName(),
                                warehouseTable, output.getColumns(), output.getRows().size(), inputDatasetIds);
                    }
                    boolean registerLayer = nodeType == EtlNodeType.OUTPUT && mode == RunMode.FULL;
                    if (registerLayer) {
                        DsDataset registered = layerDatasetRegistrar.registerNodeOutput(
                                node.getTargetLayer(),
                                node.getOutputDatasetCode(),
                                warehouseTable,
                                output.getColumns(),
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
                    log.info("Node {} completed, warehouse table {}: {}", node.getNodeKey(), warehouseTable, agentResult);
                } catch (Exception e) {
                    failed = true;
                    failedNodeKey = node.getNodeKey();
                    skipReason = "éºåå£ " + node.getNodeKey() + " æ¾¶è¾«è§¦éå±¼ç¬å¨åæ¹­æ©æ¯î";
                    nodeRun.setStatus(JobRunStatus.FAILED.name());
                    nodeRun.setErrorLog(e.getMessage());
                    nodeRun.setFinishedAt(LocalDateTime.now());
                    nodeRunMapper.updateById(nodeRun);
                    job.setErrorMsg("Node " + node.getNodeKey() + " failed: " + e.getMessage());
                    log.error("Node execution failed", e);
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
        eventPublisher.publishEvent(new EtlFlowRunCompletedEvent(
                this, job.getId(), flowId, flow.getSourceSessionKey(),
                outputDatasetId, mode, ok, job.getErrorMsg(), failedNodeKey));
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
     * åå»ºå¹¶æä¹åæ°çä½ä¸è¿è¡è®°å½ã
     *
     * @param flowId    æµç¨ ID
     * @param mode      è¿è¡æ¨¡å¼
     * @param triggerBy è§¦åèæ è¯
     * @return æ°å»ºçä½ä¸è¿è¡å®ä½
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
     * åå»ºå¹¶æä¹åèç¹è¿è¡è®°å½ã
     *
     * @param jobRunId ä½ä¸è¿è¡ ID
     * @param node     æµç¨èç¹
     * @return æ°å»ºçèç¹è¿è¡å®ä½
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
     * å è½½èç¹è¾å¥æ°æ®å°ä¸´æ¶å­å¨ï¼ä¼åä»ä¸æ¸¸èç¹ï¼å¦åä»æ°æ®éå¼ç¨ã
     *
     * @param node              å½åèç¹
     * @param edges             æµç¨è¾¹åè¡¨
     * @param nodeMap           èç¹é®å°èç¹çæ å°
     * @param nodeOutputTables  å·²æ§è¡èç¹çæ°ä»è¾åºè¡¨æ å°
     * @param jobRunId          ä½ä¸è¿è¡ ID
     * @param storageKey        å½åèç¹å­å¨é®
     * @param mode              è¿è¡æ¨¡å¼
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
     * ä»ä¸æ¸¸èç¹çæ°ä»è¾åºè¡¨å è½½æ°æ®å°ä¸´æ¶å­å¨ã
     *
     * @param upstreamEdges     ä¸æ¸¸è¾¹åè¡¨
     * @param nodeOutputTables  å·²æ§è¡èç¹çæ°ä»è¾åºè¡¨æ å°
     * @param nodeMap           èç¹é®å°èç¹çæ å°
     * @param jobRunId          ä½ä¸è¿è¡ ID
     * @param storageKey        ä¸»è¾å¥å­å¨é®
     * @param limit             æå¤§å è½½è¡æ°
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
     * æå»ºèç¹è¾å¥ä¸ä¸æç JSON æè¿°ï¼ä¾ Agent ä½¿ç¨ã
     *
     * @param node              å½åèç¹
     * @param edges             æµç¨è¾¹åè¡¨
     * @param nodeMap           èç¹é®å°èç¹çæ å°
     * @param jobRunId          ä½ä¸è¿è¡ ID
     * @param nodeOutputTables  å·²æ§è¡èç¹çæ°ä»è¾åºè¡¨æ å°
     * @param storageKey        ä¸»è¾å¥å­å¨é®
     * @param inputDatasetIds   è¾å¥æ°æ®é ID åè¡¨
     * @return è¾å¥ä¸ä¸æ JSON å­ç¬¦ä¸²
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
     * åè¾å¥æè¿°åè¡¨è¿½å åä¸ªæ°æ®éçåä¿¡æ¯ã
     *
     * @param inputs         è¾å¥æè¿°åè¡¨
     * @param storageKey     å­å¨é®
     * @param primary        æ¯å¦ä¸ºä¸»è¾å¥
     * @param nodeKey        èç¹é®
     * @param warehouseTable æ°ä»è¡¨å
     * @param dataset        ä¸´æ¶æ°æ®é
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
     * æéå¶æªæ­è¡æ°æ®åè¡¨ã
     *
     * @param rows  åå§è¡æ°æ®
     * @param limit æå¤§è¡æ°
     * @return æªæ­åçè¡æ°æ®åè¡¨
     */
    private List<Map<String, Object>> trimRows(List<Map<String, Object>> rows, int limit) {
        if (limit > 0 && limit != Integer.MAX_VALUE && rows.size() > limit) {
            return rows.subList(0, limit);
        }
        return rows;
    }

    /**
     * è§£æèç¹ç inputDatasetRefs å­ç¬¦ä¸²ä¸ºæ°æ®é ID åè¡¨ã
     *
     * @param refs JSON æ°ç»æéå·åéç ID å­ç¬¦ä¸²
     * @return æ°æ®é ID åè¡¨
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
     * å°æµç¨æåä¸èç¹çè¾åºåå¥æµç¨è¾åºæ°æ®éå¹¶éå»ºç´¢å¼ã
     *
     * @param flow              æµç¨å®ä½
     * @param ordered           æææåºåçèç¹åè¡¨
     * @param nodeOutputTables  èç¹æ°ä»è¾åºè¡¨æ å°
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
     * æä¹åèç¹è¾åºæ°æ®éåä¿¡æ¯å°æ°æ®åºã
     *
     * @param jobRunId       ä½ä¸è¿è¡ ID
     * @param nodeId         èç¹ ID
     * @param storageKey     ä¸´æ¶å­å¨é®
     * @param warehouseTable æ°ä»è¾åºè¡¨å
     * @param output         èç¹è¾åºä¸´æ¶æ°æ®é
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
     * åå»ºç¶æä¸º SKIPPED çèç¹è¿è¡è®°å½ã
     *
     * @param jobRunId ä½ä¸è¿è¡ ID
     * @param node     è¢«è·³è¿çèç¹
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

    private static String truncateLog(String text) {
        if (text == null) {
            return null;
        }
        return text.length() > 4000 ? text.substring(0, 3999) + "..." : text;
    }

    /**
     * å°ä¸´æ¶æ°æ®éçå schema åºååä¸º JSON å­ç¬¦ä¸²ã
     *
     * @param storageKey å­å¨é®
     * @return å schema JSONï¼æ°æ®éä¸å­å¨æ¶è¿å "[]"
     */
    private String schemaJson(String storageKey) throws JsonProcessingException {
        NodeTempDatasetStore.TempDataset ds = tempStore.get(storageKey);
        if (ds == null) {
            return "[]";
        }
        return objectMapper.writeValueAsString(ds.getColumns());
    }

    /**
     * å¯¹ DAG èç¹è¿è¡æææåºï¼å¯ééå®å°ç®æ èç¹åå¶ä¸æ¸¸ã
     *
     * @param nodes         èç¹åè¡¨
     * @param edges         è¾¹åè¡¨
     * @param targetNodeKey ç®æ èç¹é®ï¼null è¡¨ç¤ºæåºå¨é¨èç¹
     * @return æææåºåçèç¹åè¡¨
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
     * è®¡ç®ç®æ èç¹çææä¸æ¸¸èç¹é®éåã
     *
     * @param targetNodeKey ç®æ èç¹é®
     * @param edges         è¾¹åè¡¨
     * @return ä¸æ¸¸èç¹é®éåï¼ä¸å«ç®æ èç¹æ¬èº«ï¼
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

    /**
     * æ ¹æ®èç¹ç±»åè¿åé»è®¤ prompt ææ¬ã
     *
     * @param node æµç¨èç¹
     * @return é»è®¤ prompt
     */
    private static String composeTransformPrompt(EtlNodeType type, String userPrompt) {
        String instruction = type.getDefaultInstruction();
        if (instruction == null || instruction.isBlank()) {
            instruction = "æèç¹ç±»åå®ææ°æ®å å·¥";
        }
        if (userPrompt != null && !userPrompt.isBlank()) {
            return instruction + "\nç¨æ·è¯´æï¼" + userPrompt.trim();
        }
        return instruction;
    }
}
