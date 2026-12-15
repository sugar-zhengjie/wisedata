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
    private final LayerDatasetRegistrar layerDatasetRegistrar;
    private final DataQualityService dataQualityService;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 按拓扑顺序执行 DAG 流程，逐节点运行 Agent 并持久化输出。
     *
     * @param flowId        流程 ID
     * @param mode          运行模式（全量/预览）
     * @param triggerBy     触发者标识
     * @param targetNodeKey 目标节点键，非 null 时仅执行该节点及其上游
     * @return 作业运行记录
     */
    public EtlJobRun execute(Long flowId, RunMode mode, String triggerBy, String targetNodeKey) {
        EtlFlow flow = flowMapper.selectById(flowId);
        if (flow == null) {
            throw new BizException("flow not found");
        }
        List<EtlFlowNode> nodes = nodeMapper.selectList(new LambdaQueryWrapper<EtlFlowNode>()
                .eq(EtlFlowNode::getFlowId, flowId));
        List<EtlFlowEdge> edges = edgeMapper.selectList(new LambdaQueryWrapper<EtlFlowEdge>()
                .eq(EtlFlowEdge::getFlowId, flowId));

        dataQualityService.assertEtlGate(flowId);
        EtlJobRun job = createJob(flowId, mode, triggerBy);
        cancellationRegistry.register(job.getId());

        List<EtlFlowNode> ordered = topologicalSort(nodes, edges, targetNodeKey);
        Map<String, EtlFlowNode> nodeMap = nodes.stream()
                .collect(Collectors.toMap(EtlFlowNode::getNodeKey, n -> n, (a, b) -> a));
        Map<String, String> nodeOutputTables = new HashMap<>();
        boolean failed = false;
        List<EtlFlowNode> orderedForEvent = ordered;

        try {
            for (EtlFlowNode node : ordered) {
                if (cancellationRegistry.isCancelled(job.getId())) {
                    job.setStatus(JobRunStatus.CANCELLED.name());
                    job.setErrorMsg("job cancelled");
                    break;
                }
                if (failed) {
                    createSkippedNodeRun(job.getId(), node);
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
                    String sessionId = "run-" + job.getId();

                    String agentResult;
                    if (nodeType == EtlNodeType.INPUT) {
                        agentResult = "input datasets loaded";
                    } else if (nodeType == EtlNodeType.OUTPUT) {
                        agentResult = "output sink";
                    } else if (nodeType.isTransform()) {
                        String rawPrompt = composeTransformPrompt(nodeType, node.getPrompt());
                        NormalizedQueryResult normalized = queryClarifyNormalizeAgent.normalize(
                                rawPrompt, nodeRun.getInputSchema(), inputContextDesc, inputDatasetIds,
                                flowId, node.getId(), sessionId);
                        nodeRun.setNormalizedQuery(objectMapper.writeValueAsString(normalized));
                        log.info("Node {} ({}) normalized: {}", node.getNodeKey(), nodeType, normalized.getCanonicalQuery());
                        agentResult = etlCleanAgent.executeNode(
                                normalized.getCanonicalQuery(), nodeRun.getInputSchema(), inputContextDesc,
                                inputDatasetIds, storageKey, flowId, node.getId(), sessionId);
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
                    nodeRun.setFinishedAt(LocalDateTime.now());
                    nodeRunMapper.updateById(nodeRun);

                    String warehouseTable = etlNodeWarehouseService.writeNodeOutput(
                            flow.getId(), job.getId(), node.getId(), output.getColumns(), output.getRows());
                    persistNodeDataset(job.getId(), node.getId(), storageKey, warehouseTable, output);
                    schemaVectorService.reindexEtlNode(
                            flow.getId(), job.getId(), node.getId(), node.getNodeKey(),
                            warehouseTable, output.getColumns());
                    boolean registerLayer = nodeType == EtlNodeType.OUTPUT;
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
            publishRunCompletedIfNeeded(flowId, flow, mode, job, orderedForEvent);
        }
        return job;
    }

    private void publishRunCompletedIfNeeded(Long flowId, EtlFlow flow, RunMode mode, EtlJobRun job,
                                             List<EtlFlowNode> ordered) {
        if (mode != RunMode.FULL || flow.getSourceSessionKey() == null || flow.getSourceSessionKey().isBlank()) {
            return;
        }
        boolean ok = JobRunStatus.SUCCESS.name().equals(job.getStatus());
        Long outputDatasetId = resolveOutputDatasetId(ordered, flow);
        eventPublisher.publishEvent(new EtlFlowRunCompletedEvent(
                this, job.getId(), flowId, flow.getSourceSessionKey(),
                outputDatasetId, mode, ok, job.getErrorMsg()));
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
        nd.setSampleJson(objectMapper.writeValueAsString(output.getRows().subList(0, sampleSize)));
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
    private void createSkippedNodeRun(Long jobRunId, EtlFlowNode node) {
        EtlNodeRun nodeRun = new EtlNodeRun();
        nodeRun.setJobRunId(jobRunId);
        nodeRun.setNodeId(node.getId());
        nodeRun.setNodeKey(node.getNodeKey());
        nodeRun.setStatus(JobRunStatus.SKIPPED.name());
        nodeRun.setFinishedAt(LocalDateTime.now());
        nodeRunMapper.insert(nodeRun);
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

    /**
     * 根据节点类型返回默认 prompt 文本。
     *
     * @param node 流程节点
     * @return 默认 prompt
     */
    private static String composeTransformPrompt(EtlNodeType type, String userPrompt) {
        String instruction = type.getDefaultInstruction();
        if (instruction == null || instruction.isBlank()) {
            instruction = "按节点类型完成数据加工";
        }
        if (userPrompt != null && !userPrompt.isBlank()) {
            return instruction + "\n用户说明：" + userPrompt.trim();
        }
        return instruction;
    }
}
