package com.wisedata.etl.flow;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.EtlNodeType;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.config.EtlProperties;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.EtlFlow;
import com.wisedata.core.entity.EtlFlowEdge;
import com.wisedata.core.entity.EtlFlowNode;
import com.wisedata.core.etl.EtlFlowApprovalGate;
import com.wisedata.core.mapper.EtlFlowEdgeMapper;
import com.wisedata.core.mapper.EtlFlowMapper;
import com.wisedata.core.mapper.EtlFlowNodeMapper;
import com.wisedata.core.warehouse.WarehouseTableNaming;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.*;

@Service
@RequiredArgsConstructor
public class EtlFlowGraphValidator implements EtlFlowApprovalGate {

    private final EtlFlowMapper flowMapper;
    private final EtlFlowNodeMapper nodeMapper;
    private final EtlFlowEdgeMapper edgeMapper;
    private final DatasetService datasetService;
    private final ObjectMapper objectMapper;
    private final EtlProperties etlProperties;
    private final EtlFlowSchemaLineageValidator schemaLineageValidator;
    private final EtlFlowJoinColumnRefSanitizer joinColumnRefSanitizer;

    @Override
    public void validateForApproval(Long flowId) {
        EtlFlow flow = flowMapper.selectById(flowId);
        if (flow == null) {
            throw new BizException("流程不存在");
        }
        List<EtlFlowNode> nodes = nodeMapper.selectList(new LambdaQueryWrapper<EtlFlowNode>()
                .eq(EtlFlowNode::getFlowId, flowId));
        List<EtlFlowEdge> edges = edgeMapper.selectList(new LambdaQueryWrapper<EtlFlowEdge>()
                .eq(EtlFlowEdge::getFlowId, flowId));
        EtlFlowNodeFieldSanitizer.normalizePersistedUnion(nodes, edges);
        joinColumnRefSanitizer.rewritePersistedNodes(nodes, edges);
        if (nodes.isEmpty()) {
            throw new BizException("流程至少需要一个节点");
        }

        long inputCount = nodes.stream().filter(n -> isType(n, EtlNodeType.INPUT)).count();
        long outputCount = nodes.stream().filter(n -> isType(n, EtlNodeType.OUTPUT)).count();
        if (inputCount < 1) {
            throw new BizException("流程至少需要一个「输入」节点");
        }
        if (outputCount < 1) {
            throw new BizException("流程至少需要一个「输出」节点");
        }

        Map<String, EtlFlowNode> nodeMap = new HashMap<>();
        for (EtlFlowNode n : nodes) {
            nodeMap.put(n.getNodeKey(), n);
        }
        Map<String, List<String>> adj = new HashMap<>();
        Map<String, Integer> indegree = new HashMap<>();
        for (EtlFlowNode n : nodes) {
            adj.putIfAbsent(n.getNodeKey(), new ArrayList<>());
            indegree.putIfAbsent(n.getNodeKey(), 0);
        }
        for (EtlFlowEdge e : edges) {
            if (!nodeMap.containsKey(e.getFromNodeKey()) || !nodeMap.containsKey(e.getToNodeKey())) {
                throw new BizException("连线引用了不存在的节点");
            }
            adj.get(e.getFromNodeKey()).add(e.getToNodeKey());
            indegree.merge(e.getToNodeKey(), 1, Integer::sum);
        }

        List<EtlFlowNode> topo = topologicalSort(nodes, adj, indegree);
        if (topo.size() != nodes.size()) {
            throw new BizException("流程图存在环或无效拓扑，请检查连线");
        }

        Long projectId = ProjectContextHolder.requireProjectId();
        for (EtlFlowNode n : nodes) {
            EtlNodeType type = EtlNodeType.from(n.getNodeType());
            if (type == EtlNodeType.INPUT) {
                List<Long> refs = parseDatasetRefs(n.getInputDatasetRefs());
                if (refs.isEmpty()) {
                    throw new BizException("输入节点「" + n.getNodeName() + "」未绑定数据集");
                }
                for (Long id : refs) {
                    DsDataset ds = datasetService.getById(id);
                    if (ds.getProjectId() != null && !ds.getProjectId().equals(projectId)) {
                        throw new BizException("输入节点「" + n.getNodeName() + "」绑定了其他项目的数据集");
                    }
                }
                if (hasIncoming(n.getNodeKey(), edges)) {
                    throw new BizException("输入节点「" + n.getNodeName() + "」不应有上游连线");
                }
            }
            if (type == EtlNodeType.OUTPUT) {
                List<EtlFlowEdge> incoming = edges.stream()
                        .filter(e -> e.getToNodeKey().equals(n.getNodeKey())).toList();
                if (incoming.isEmpty()) {
                    throw new BizException("输出节点「" + n.getNodeName() + "」需要连接上游清洗节点");
                }
                if (incoming.size() > 1) {
                    throw new BizException("输出节点「" + n.getNodeName() + "」只能有一个上游（首版不支持多路合并）");
                }
                if (!StringUtils.hasText(n.getTargetLayer()) || !StringUtils.hasText(n.getOutputDatasetCode())) {
                    throw new BizException("输出节点「" + n.getNodeName() + "」需填写目标层与输出数据集编码");
                }
                try {
                    WarehouseTableNaming.normalizeLayer(n.getTargetLayer());
                    WarehouseTableNaming.normalizeCode(n.getOutputDatasetCode());
                } catch (Exception ex) {
                    throw new BizException("输出节点「" + n.getNodeName() + "」层或编码不合法：" + ex.getMessage());
                }
                for (EtlFlowEdge outEdge : edges) {
                    if (outEdge.getFromNodeKey().equals(n.getNodeKey())) {
                        throw new BizException("输出节点「" + n.getNodeName() + "」之后不能再连接下游节点");
                    }
                }
            }
            if (type.isTransform() && !etlProperties.isAllowRuntimeAgentTransform()) {
                boolean askPassthrough = etlProperties.isPassthroughAskWarehouseTransformNodes()
                        && isAskWarehouseFlow(flow)
                        && isBlankNodeConfig(n.getNodeConfigJson());
                EtlNodeConfigValidator.assertStructuredExecutableOrPassthrough(
                        n.getNodeKey(), n.getNodeName(), type, n.getNodeConfigJson(), askPassthrough);
            }
        }

        Set<String> inputKeys = nodes.stream()
                .filter(n -> isType(n, EtlNodeType.INPUT))
                .map(EtlFlowNode::getNodeKey)
                .collect(java.util.stream.Collectors.toSet());
        Set<String> reachableFromInput = new HashSet<>();
        for (String start : inputKeys) {
            bfsReachable(start, adj, reachableFromInput);
        }
        boolean anyOutputReachable = nodes.stream()
                .filter(n -> isType(n, EtlNodeType.OUTPUT))
                .map(EtlFlowNode::getNodeKey)
                .anyMatch(reachableFromInput::contains);
        if (!anyOutputReachable) {
            throw new BizException("从输入节点无法到达任何输出节点，请检查连线");
        }
        schemaLineageValidator.validatePersistedNodes(nodes, edges);
    }

    private static boolean isType(EtlFlowNode n, EtlNodeType type) {
        return type.name().equalsIgnoreCase(n.getNodeType());
    }

    private static boolean isAskWarehouseFlow(EtlFlow flow) {
        return StringUtils.hasText(flow.getSourceSessionKey())
                || (flow.getName() != null && flow.getName().startsWith("问数建仓"));
    }

    private static boolean isBlankNodeConfig(String config) {
        return config == null || config.isBlank() || "{}".equals(config.trim());
    }

    public void validateColumnLineageOnSave(com.wisedata.etl.flow.dto.FlowSaveRequest request) {
        schemaLineageValidator.validateSaveRequest(request);
    }

    private static boolean hasIncoming(String nodeKey, List<EtlFlowEdge> edges) {
        return edges.stream().anyMatch(e -> e.getToNodeKey().equals(nodeKey));
    }

    private List<Long> parseDatasetRefs(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return List.of();
        }
    }

    private static void bfsReachable(String start, Map<String, List<String>> adj, Set<String> seen) {
        Deque<String> q = new ArrayDeque<>();
        q.add(start);
        while (!q.isEmpty()) {
            String k = q.poll();
            if (!seen.add(k)) {
                continue;
            }
            for (String next : adj.getOrDefault(k, List.of())) {
                q.add(next);
            }
        }
    }

    private static List<EtlFlowNode> topologicalSort(List<EtlFlowNode> nodes,
                                                     Map<String, List<String>> adj,
                                                     Map<String, Integer> indegree) {
        Map<String, EtlFlowNode> nodeMap = new HashMap<>();
        for (EtlFlowNode n : nodes) {
            nodeMap.put(n.getNodeKey(), n);
        }
        Deque<String> queue = new ArrayDeque<>();
        for (Map.Entry<String, Integer> e : indegree.entrySet()) {
            if (e.getValue() == 0) {
                queue.add(e.getKey());
            }
        }
        List<EtlFlowNode> ordered = new ArrayList<>();
        while (!queue.isEmpty()) {
            String key = queue.poll();
            ordered.add(nodeMap.get(key));
            for (String next : adj.getOrDefault(key, List.of())) {
                indegree.merge(next, -1, Integer::sum);
                if (indegree.get(next) == 0) {
                    queue.add(next);
                }
            }
        }
        return ordered;
    }
}