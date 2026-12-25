package com.wisedata.etl.flow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wisedata.common.enums.EtlNodeType;
import com.wisedata.core.entity.EtlFlowEdge;
import com.wisedata.core.entity.EtlFlowNode;
import com.wisedata.etl.flow.dto.FlowEdgeRequest;
import com.wisedata.etl.flow.dto.FlowNodeRequest;
import com.wisedata.etl.flow.dto.FlowSaveRequest;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * MySQL JSON 列不接受空字符串；LLM 构图常对非 INPUT 节点留空 inputDatasetRefs。
 */
public final class EtlFlowNodeFieldSanitizer {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private EtlFlowNodeFieldSanitizer() {
    }

    public static void normalizeGraph(FlowSaveRequest graph) {
        if (graph == null || graph.getNodes() == null) {
            return;
        }
        Map<String, List<String>> incoming = incomingByTarget(graph.getEdges());
        for (FlowNodeRequest n : graph.getNodes()) {
            n.setInputDatasetRefs(sanitizeInputDatasetRefs(n.getInputDatasetRefs()));
            if (n.getNodeType() != null && EtlNodeType.UNION_ROWS.name().equalsIgnoreCase(n.getNodeType())) {
                n.setNodeConfigJson(ensureUnionInputKeys(n.getNodeConfigJson(), incoming.get(n.getNodeKey())));
            }
        }
    }

    private static Map<String, List<String>> incomingByTarget(List<FlowEdgeRequest> edges) {
        Map<String, List<String>> map = new LinkedHashMap<>();
        if (edges == null) {
            return map;
        }
        for (FlowEdgeRequest e : edges) {
            if (e.getToNodeKey() == null || e.getFromNodeKey() == null) {
                continue;
            }
            map.computeIfAbsent(e.getToNodeKey(), k -> new ArrayList<>()).add(e.getFromNodeKey());
        }
        return map;
    }

    /** 审批/运行前对库内节点做与保存时一致的 UNION 配置补齐（仅内存，不写库）。 */
    public static void normalizePersistedUnion(List<EtlFlowNode> nodes, List<EtlFlowEdge> edges) {
        if (nodes == null || edges == null) {
            return;
        }
        Map<String, List<String>> incoming = new LinkedHashMap<>();
        for (EtlFlowEdge e : edges) {
            incoming.computeIfAbsent(e.getToNodeKey(), k -> new ArrayList<>()).add(e.getFromNodeKey());
        }
        for (EtlFlowNode n : nodes) {
            if (n.getNodeType() != null && EtlNodeType.UNION_ROWS.name().equalsIgnoreCase(n.getNodeType())) {
                n.setNodeConfigJson(ensureUnionInputKeys(n.getNodeConfigJson(), incoming.get(n.getNodeKey())));
            }
        }
    }

    /** UNION_ROWS 未配 inputKeys 时按连线上游顺序补齐，便于无 LLM 结构化直算。 */
    private static String ensureUnionInputKeys(String nodeConfigJson, List<String> upstreamKeys) {
        if (upstreamKeys == null || upstreamKeys.size() < 2) {
            return nodeConfigJson;
        }
        try {
            ObjectNode root = StringUtils.hasText(nodeConfigJson)
                    ? (ObjectNode) MAPPER.readTree(nodeConfigJson)
                    : MAPPER.createObjectNode();
            JsonNode keys = root.path("inputKeys");
            if (keys.isArray() && keys.size() >= 2) {
                return nodeConfigJson;
            }
            ArrayNode arr = MAPPER.createArrayNode();
            upstreamKeys.forEach(arr::add);
            root.set("inputKeys", arr);
            if (!root.has("executionMode")) {
                root.put("executionMode", "STRUCTURED");
            }
            return MAPPER.writeValueAsString(root);
        } catch (Exception e) {
            return nodeConfigJson;
        }
    }

    public static String sanitizeInputDatasetRefs(String refs) {
        if (!StringUtils.hasText(refs)) {
            return "[]";
        }
        String trimmed = refs.trim();
        if (trimmed.isEmpty()) {
            return "[]";
        }
        try {
            JsonNode node = MAPPER.readTree(trimmed);
            if (node.isArray()) {
                return MAPPER.writeValueAsString(node);
            }
            if (node.isNumber()) {
                return "[" + node.asLong() + "]";
            }
        } catch (Exception ignored) {
            // fall through
        }
        return "[]";
    }
}