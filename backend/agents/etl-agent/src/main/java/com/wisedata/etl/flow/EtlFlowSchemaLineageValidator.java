package com.wisedata.etl.flow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.enums.EtlNodeType;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDatasetColumn;
import com.wisedata.core.entity.EtlFlowEdge;
import com.wisedata.core.entity.EtlFlowNode;
import com.wisedata.etl.flow.dto.FlowNodeRequest;
import com.wisedata.etl.flow.dto.FlowSaveRequest;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 按拓扑推演各节点输出列，校验 nodeConfig 引用的字段是否存在于上游。
 */
@Component
public class EtlFlowSchemaLineageValidator {

    private static final Pattern BRACE_COL = Pattern.compile("\\{([^}]+)}");
    private final ObjectMapper objectMapper;
    private final DatasetService datasetService;

    public EtlFlowSchemaLineageValidator(ObjectMapper objectMapper, DatasetService datasetService) {
        this.objectMapper = objectMapper;
        this.datasetService = datasetService;
    }

    public void validateSaveRequest(FlowSaveRequest request) {
        if (request.getNodes() == null || request.getNodes().isEmpty()) {
            return;
        }
        List<EtlFlowNode> nodes = request.getNodes().stream().map(this::toEntityNode).toList();
        List<EtlFlowEdge> edges = request.getEdges() == null ? List.of()
                : request.getEdges().stream().map(e -> {
            EtlFlowEdge edge = new EtlFlowEdge();
            edge.setFromNodeKey(e.getFromNodeKey());
            edge.setToNodeKey(e.getToNodeKey());
            return edge;
        }).toList();
        validate(nodes, edges);
    }

    public void validatePersistedNodes(List<EtlFlowNode> nodes, List<EtlFlowEdge> edges) {
        validate(nodes, edges);
    }

    private void validate(List<EtlFlowNode> nodes, List<EtlFlowEdge> edges) {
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
            adj.get(e.getFromNodeKey()).add(e.getToNodeKey());
            indegree.merge(e.getToNodeKey(), 1, Integer::sum);
        }
        List<EtlFlowNode> ordered = topologicalSort(nodes, adj, indegree);
        if (ordered.size() != nodes.size()) {
            throw new BizException("流程图存在环，无法校验字段链路");
        }
        Map<String, Set<String>> outputs = new HashMap<>();
        for (EtlFlowNode node : ordered) {
            EtlNodeType type = EtlNodeType.from(node.getNodeType());
            Set<String> inputCols = resolveInputColumns(node, edges, outputs, nodeMap);
            assertReferences(node, type, inputCols, nodeMap, outputs);
            outputs.put(node.getNodeKey(), simulateOutputColumns(node, type, inputCols, nodeMap, outputs));
        }
    }

    private Set<String> resolveInputColumns(
            EtlFlowNode node,
            List<EtlFlowEdge> edges,
            Map<String, Set<String>> outputs,
            Map<String, EtlFlowNode> nodeMap) {
        EtlNodeType type = EtlNodeType.from(node.getNodeType());
        if (type == EtlNodeType.INPUT) {
            return loadDatasetColumns(node);
        }
        if (type == EtlNodeType.UNION_ROWS) {
            JsonNode root = parseConfig(node.getNodeConfigJson());
            Set<String> cols = new LinkedHashSet<>();
            for (String key : readStringList(root, "inputKeys")) {
                cols.addAll(outputs.getOrDefault(key, Set.of()));
            }
            return cols;
        }
        if (type == EtlNodeType.JOIN) {
            JsonNode root = parseConfig(node.getNodeConfigJson());
            String leftKey = text(root, "leftInputKey");
            String rightKey = text(root, "rightInputKey");
            Set<String> left = new LinkedHashSet<>(outputs.getOrDefault(leftKey, Set.of()));
            Set<String> right = outputs.getOrDefault(rightKey, Set.of()).stream()
                    .map(c -> "r_" + c)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            Set<String> merged = new LinkedHashSet<>(left);
            merged.addAll(right);
            return merged;
        }
        List<EtlFlowEdge> incoming = edges.stream()
                .filter(e -> e.getToNodeKey().equals(node.getNodeKey()))
                .toList();
        if (incoming.isEmpty()) {
            return loadDatasetColumns(node);
        }
        Set<String> cols = new LinkedHashSet<>();
        for (EtlFlowEdge e : incoming) {
            cols.addAll(outputs.getOrDefault(e.getFromNodeKey(), Set.of()));
        }
        return cols;
    }

    private void assertReferences(
            EtlFlowNode node,
            EtlNodeType type,
            Set<String> available,
            Map<String, EtlFlowNode> nodeMap,
            Map<String, Set<String>> outputs) {
        String label = label(node);
        JsonNode root = parseConfig(node.getNodeConfigJson());
        switch (type) {
            case SELECT_COLUMNS -> requireAll(root, "columns", label, available);
            case FILTER_ROWS -> {
                JsonNode conditions = root.path("conditions");
                if (conditions.isArray()) {
                    for (JsonNode c : conditions) {
                        requireColumn(c.path("column").asText(), label, available);
                    }
                }
            }
            case DEDUPLICATE -> requireAll(root, "columns", label, available);
            case GROUP_AGGREGATE -> {
                requireAll(root, "groupBy", label, available);
                JsonNode aggs = root.path("aggregates");
                if (aggs.isArray()) {
                    for (JsonNode a : aggs) {
                        String col = a.path("column").asText("");
                        if (!"*".equals(col)) {
                            requireColumn(col, label, available);
                        }
                    }
                }
            }
            case FILL_NULL, REPLACE_VALUES -> {
                JsonNode rules = root.path("rules");
                if (rules.isArray()) {
                    for (JsonNode r : rules) {
                        requireColumn(r.path("column").asText(), label, available);
                    }
                }
            }
            case JOIN -> {
                String leftKey = text(root, "leftInputKey");
                String rightKey = text(root, "rightInputKey");
                Set<String> leftCols = outputs.getOrDefault(leftKey, Set.of());
                Set<String> rightCols = outputs.getOrDefault(rightKey, Set.of());
                requireColumn(root.path("leftKeyColumn").asText(), label + "（左表）", leftCols);
                requireColumn(root.path("rightKeyColumn").asText(), label + "（右表）", rightCols);
            }
            case SORT_ROWS -> {
                JsonNode orders = root.path("orders");
                if (orders.isArray()) {
                    for (JsonNode o : orders) {
                        requireColumn(o.path("column").asText(), label, available);
                    }
                }
            }
            case ADD_COLUMN -> {
                String expr = root.path("expression").asText("");
                Matcher m = BRACE_COL.matcher(expr);
                while (m.find()) {
                    requireColumn(m.group(1).trim(), label, available);
                }
            }
            case MERGE_COLUMNS -> requireAll(root, "sourceColumns", label, available);
            case ROW_TO_COLUMN -> {
                requireAll(root, "rowKeys", label, available);
                requireColumn(root.path("pivotColumn").asText(), label, available);
                requireColumn(root.path("valueColumn").asText(), label, available);
            }
            case COLUMN_TO_ROW -> {
                requireAll(root, "idColumns", label, available);
                requireAll(root, "valueColumns", label, available);
            }
            case MATRIX_TRANSPOSE -> {
                String h = root.path("headerColumn").asText("");
                if (StringUtils.hasText(h)) {
                    requireColumn(h, label, available);
                }
            }
            case UNION_ROWS -> {
                for (String key : readStringList(root, "inputKeys")) {
                    if (!outputs.containsKey(key)) {
                        throw new BizException("节点「" + label + "」的上游节点「" + key + "」不存在或未先于本节点推演");
                    }
                }
            }
            default -> {
            }
        }
    }

    private Set<String> simulateOutputColumns(
            EtlFlowNode node,
            EtlNodeType type,
            Set<String> input,
            Map<String, EtlFlowNode> nodeMap,
            Map<String, Set<String>> outputs) {
        JsonNode root = parseConfig(node.getNodeConfigJson());
        return switch (type) {
            case INPUT -> input;
            case OUTPUT -> input;
            case SELECT_COLUMNS -> {
                boolean drop = "drop".equalsIgnoreCase(root.path("mode").asText("keep"));
                List<String> cols = readStringList(root, "columns");
                if (drop) {
                    Set<String> out = new LinkedHashSet<>(input);
                    for (String c : cols) {
                        out.remove(EtlFlowColumnNames.resolvePhysical(c, input));
                    }
                    yield out;
                }
                yield EtlFlowColumnNames.resolvePhysicalAll(cols, input);
            }
            case GROUP_AGGREGATE -> {
                Set<String> out = new LinkedHashSet<>(
                        EtlFlowColumnNames.resolvePhysicalAll(readStringList(root, "groupBy"), input));
                JsonNode aggs = root.path("aggregates");
                if (aggs.isArray()) {
                    for (JsonNode a : aggs) {
                        String alias = a.path("alias").asText("");
                        if (StringUtils.hasText(alias)) {
                            out.add(alias.trim());
                        } else {
                            out.add(a.path("column").asText("col") + "_"
                                    + a.path("fn").asText("agg").toLowerCase(Locale.ROOT));
                        }
                    }
                }
                yield out;
            }
            case ADD_COLUMN -> {
                Set<String> out = new LinkedHashSet<>(input);
                String name = root.path("columnName").asText("");
                if (StringUtils.hasText(name)) {
                    out.add(name.trim());
                }
                yield out;
            }
            case MERGE_COLUMNS -> {
                Set<String> out = new LinkedHashSet<>(input);
                String name = root.path("newColumn").asText("");
                if (StringUtils.hasText(name)) {
                    out.add(name.trim());
                }
                yield out;
            }
            case JOIN -> {
                String leftKey = text(root, "leftInputKey");
                String rightKey = text(root, "rightInputKey");
                Set<String> left = new LinkedHashSet<>(outputs.getOrDefault(leftKey, Set.of()));
                outputs.getOrDefault(rightKey, Set.of()).forEach(c -> left.add("r_" + c));
                yield left;
            }
            case UNION_ROWS -> {
                List<String> keys = readStringList(root, "inputKeys");
                if (!keys.isEmpty()) {
                    yield new LinkedHashSet<>(outputs.getOrDefault(keys.getFirst(), Set.of()));
                }
                yield new LinkedHashSet<>(input);
            }
            default -> new LinkedHashSet<>(input);
        };
    }

    private Set<String> loadDatasetColumns(EtlFlowNode node) {
        List<Long> ids = parseDatasetRefs(node.getInputDatasetRefs());
        if (ids.isEmpty()) {
            return Set.of();
        }
        Set<String> cols = new LinkedHashSet<>();
        for (DsDatasetColumn c : datasetService.listColumns(ids.getFirst())) {
            if (StringUtils.hasText(c.getColumnName())) {
                cols.add(c.getColumnName().trim());
            }
        }
        return cols;
    }

    private void requireAll(JsonNode root, String field, String label, Set<String> available) {
        JsonNode arr = root.path(field);
        if (!arr.isArray()) {
            return;
        }
        for (JsonNode n : arr) {
            requireColumn(n.asText(), label, available);
        }
    }

    private void requireColumn(String column, String label, Set<String> available) {
        if (!StringUtils.hasText(column)) {
            return;
        }
        String c = column.trim();
        if (available.isEmpty()) {
            return;
        }
        if (!available.contains(c)) {
            String hint = available.contains("r_" + c)
                    ? "（JOIN 右表列请使用 r_" + c + "）"
                    : "";
            throw new BizException("节点「" + label + "」引用了上游不存在的字段「" + c + "」" + hint + "；当前可用字段："
                    + String.join("、", available.stream().limit(20).toList())
                    + (available.size() > 20 ? "…" : ""));
        }
    }

    private JsonNode parseConfig(String json) {
        if (!StringUtils.hasText(json)) {
            return objectMapper.createObjectNode();
        }
        try {
            return objectMapper.readTree(json);
        } catch (Exception e) {
            return objectMapper.createObjectNode();
        }
    }

    private static String text(JsonNode root, String field) {
        return root.path(field).asText("").trim();
    }

    private static List<String> readStringList(JsonNode root, String field) {
        JsonNode arr = root.path(field);
        List<String> list = new ArrayList<>();
        if (arr.isArray()) {
            for (JsonNode n : arr) {
                if (StringUtils.hasText(n.asText())) {
                    list.add(n.asText().trim());
                }
            }
        }
        return list;
    }

    private List<Long> parseDatasetRefs(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new com.fasterxml.jackson.core.type.TypeReference<>() {});
        } catch (Exception e) {
            return List.of();
        }
    }

    private static String label(EtlFlowNode node) {
        return StringUtils.hasText(node.getNodeName()) ? node.getNodeName() : node.getNodeKey();
    }

    private EtlFlowNode toEntityNode(FlowNodeRequest n) {
        EtlFlowNode node = new EtlFlowNode();
        node.setNodeKey(n.getNodeKey());
        node.setNodeName(n.getNodeName());
        node.setNodeType(n.getNodeType());
        node.setInputDatasetRefs(n.getInputDatasetRefs());
        node.setNodeConfigJson(n.getNodeConfigJson());
        return node;
    }

    private static List<EtlFlowNode> topologicalSort(
            List<EtlFlowNode> nodes, Map<String, List<String>> adj, Map<String, Integer> indegree) {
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