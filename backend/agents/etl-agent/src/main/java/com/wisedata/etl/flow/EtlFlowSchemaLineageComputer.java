package com.wisedata.etl.flow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.enums.EtlNodeType;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDatasetColumn;
import com.wisedata.core.entity.EtlFlowEdge;
import com.wisedata.core.entity.EtlFlowNode;
import com.wisedata.etl.flow.dto.EtlFlowSchemaLineageResponse;
import com.wisedata.etl.flow.dto.EtlNodeSchemaLineageDto;
import com.wisedata.etl.flow.dto.EtlSchemaColumnDto;
import com.wisedata.etl.flow.dto.EtlUpstreamSchemaDto;
import com.wisedata.etl.flow.dto.FlowNodeRequest;
import com.wisedata.etl.flow.dto.FlowSaveRequest;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 按 DAG 拓扑推演各节点输入/输出字段及类型（设计期，不执行数据）。
 */
@Component
public class EtlFlowSchemaLineageComputer {

    private final ObjectMapper objectMapper;
    private final DatasetService datasetService;

    public EtlFlowSchemaLineageComputer(ObjectMapper objectMapper, DatasetService datasetService) {
        this.objectMapper = objectMapper;
        this.datasetService = datasetService;
    }

    public EtlFlowSchemaLineageResponse compute(FlowSaveRequest request) {
        if (request.getNodes() == null || request.getNodes().isEmpty()) {
            return new EtlFlowSchemaLineageResponse(false, null, List.of());
        }
        List<EtlFlowNode> nodes = request.getNodes().stream().map(this::toEntityNode).toList();
        List<EtlFlowEdge> edges = request.getEdges() == null ? List.of()
                : request.getEdges().stream().map(e -> {
            EtlFlowEdge edge = new EtlFlowEdge();
            edge.setFromNodeKey(e.getFromNodeKey());
            edge.setToNodeKey(e.getToNodeKey());
            return edge;
        }).toList();
        return compute(nodes, edges);
    }

    public EtlFlowSchemaLineageResponse compute(List<EtlFlowNode> nodes, List<EtlFlowEdge> edges) {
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
            if (adj.containsKey(e.getFromNodeKey())) {
                adj.get(e.getFromNodeKey()).add(e.getToNodeKey());
                indegree.merge(e.getToNodeKey(), 1, Integer::sum);
            }
        }
        List<EtlFlowNode> ordered = topologicalSort(nodes, adj, indegree);
        if (ordered.size() != nodes.size()) {
            return new EtlFlowSchemaLineageResponse(true, "流程图存在环，无法推演字段", List.of());
        }
        Map<String, List<TypedColumn>> outputs = new LinkedHashMap<>();
        List<EtlNodeSchemaLineageDto> views = new ArrayList<>();
        for (EtlFlowNode node : ordered) {
            EtlNodeType type = EtlNodeType.from(node.getNodeType());
            List<EtlUpstreamSchemaDto> inputs = resolveInputViews(node, type, edges, outputs, nodeMap);
            List<TypedColumn> flatInput = mergeInputColumns(inputs);
            List<TypedColumn> outCols = simulateOutput(node, type, flatInput, outputs, nodeMap);
            outputs.put(node.getNodeKey(), outCols);
            views.add(new EtlNodeSchemaLineageDto(
                    node.getNodeKey(),
                    node.getNodeName(),
                    type.name(),
                    inputs,
                    toDto(outCols)));
        }
        return new EtlFlowSchemaLineageResponse(false, null, views);
    }

    private List<EtlUpstreamSchemaDto> resolveInputViews(
            EtlFlowNode node,
            EtlNodeType type,
            List<EtlFlowEdge> edges,
            Map<String, List<TypedColumn>> outputs,
            Map<String, EtlFlowNode> nodeMap) {
        JsonNode root = parseConfig(node.getNodeConfigJson());
        if (type == EtlNodeType.JOIN) {
            String leftKey = text(root, "leftInputKey");
            String rightKey = text(root, "rightInputKey");
            List<EtlUpstreamSchemaDto> list = new ArrayList<>();
            appendUpstream(list, leftKey, nodeMap, outputs);
            appendUpstream(list, rightKey, nodeMap, outputs);
            if (list.size() >= 2) {
                return list;
            }
        }
        if (type == EtlNodeType.UNION_ROWS) {
            List<String> keys = readStringList(root, "inputKeys");
            if (keys.size() >= 2) {
                List<EtlUpstreamSchemaDto> list = new ArrayList<>();
                for (String key : keys) {
                    appendUpstream(list, key, nodeMap, outputs);
                }
                return list;
            }
        }
        if (type == EtlNodeType.INPUT) {
            List<TypedColumn> cols = loadDatasetColumns(node);
            return List.of(new EtlUpstreamSchemaDto(
                    node.getNodeKey(),
                    label(node),
                    toDto(cols)));
        }
        List<EtlFlowEdge> incoming = edges.stream()
                .filter(e -> e.getToNodeKey().equals(node.getNodeKey()))
                .toList();
        if (incoming.isEmpty() && type != EtlNodeType.INPUT) {
            List<TypedColumn> cols = loadDatasetColumns(node);
            if (!cols.isEmpty()) {
                return List.of(new EtlUpstreamSchemaDto(node.getNodeKey(), label(node), toDto(cols)));
            }
            return List.of();
        }
        List<EtlUpstreamSchemaDto> list = new ArrayList<>();
        for (EtlFlowEdge e : incoming) {
            appendUpstream(list, e.getFromNodeKey(), nodeMap, outputs);
        }
        return list;
    }

    private void appendUpstream(
            List<EtlUpstreamSchemaDto> list,
            String key,
            Map<String, EtlFlowNode> nodeMap,
            Map<String, List<TypedColumn>> outputs) {
        if (!StringUtils.hasText(key)) {
            return;
        }
        EtlFlowNode up = nodeMap.get(key);
        if (up == null) {
            return;
        }
        list.add(new EtlUpstreamSchemaDto(
                key,
                label(up),
                toDto(outputs.getOrDefault(key, List.of()))));
    }

    private static List<TypedColumn> mergeInputColumns(List<EtlUpstreamSchemaDto> inputs) {
        Map<String, String> merged = new LinkedHashMap<>();
        for (EtlUpstreamSchemaDto in : inputs) {
            if (in.getColumns() == null) {
                continue;
            }
            for (EtlSchemaColumnDto c : in.getColumns()) {
                if (StringUtils.hasText(c.getName())) {
                    merged.putIfAbsent(c.getName(), defaultType(c.getType()));
                }
            }
        }
        return merged.entrySet().stream()
                .map(e -> new TypedColumn(e.getKey(), e.getValue()))
                .toList();
    }

    private List<TypedColumn> simulateOutput(
            EtlFlowNode node,
            EtlNodeType type,
            List<TypedColumn> flatInput,
            Map<String, List<TypedColumn>> outputs,
            Map<String, EtlFlowNode> nodeMap) {
        JsonNode root = parseConfig(node.getNodeConfigJson());
        return switch (type) {
            case INPUT -> loadDatasetColumns(node);
            case OUTPUT -> flatInput;
            case SELECT_COLUMNS -> {
                boolean drop = "drop".equalsIgnoreCase(root.path("mode").asText("keep"));
                List<String> cols = readStringList(root, "columns");
                Set<String> inputNames = flatInput.stream().map(TypedColumn::name).collect(Collectors.toCollection(LinkedHashSet::new));
                if (drop) {
                    Set<String> dropSet = EtlFlowColumnNames.resolvePhysicalAll(cols, inputNames);
                    yield flatInput.stream().filter(c -> !dropSet.contains(c.name())).toList();
                }
                yield project(flatInput, EtlFlowColumnNames.resolvePhysicalAll(cols, inputNames).stream().toList());
            }
            case GROUP_AGGREGATE -> {
                Set<String> inputNames = flatInput.stream().map(TypedColumn::name).collect(Collectors.toCollection(LinkedHashSet::new));
                List<String> groupBy = EtlFlowColumnNames.resolvePhysicalAll(readStringList(root, "groupBy"), inputNames)
                        .stream().toList();
                List<TypedColumn> out = new ArrayList<>(project(flatInput, groupBy));
                JsonNode aggs = root.path("aggregates");
                if (aggs.isArray()) {
                    for (JsonNode a : aggs) {
                        String alias = a.path("alias").asText("");
                        String name = StringUtils.hasText(alias)
                                ? alias.trim()
                                : a.path("column").asText("col") + "_"
                                        + a.path("fn").asText("agg").toLowerCase(Locale.ROOT);
                        out.add(new TypedColumn(name, "NUMBER"));
                    }
                }
                yield out;
            }
            case ADD_COLUMN -> {
                List<TypedColumn> out = new ArrayList<>(flatInput);
                String name = root.path("columnName").asText("");
                if (StringUtils.hasText(name)) {
                    out.add(new TypedColumn(name.trim(), "STRING"));
                }
                yield out;
            }
            case MERGE_COLUMNS -> {
                List<TypedColumn> out = new ArrayList<>(flatInput);
                String name = root.path("newColumn").asText("");
                if (StringUtils.hasText(name)) {
                    out.add(new TypedColumn(name.trim(), "STRING"));
                }
                yield out;
            }
            case JOIN -> {
                String leftKey = text(root, "leftInputKey");
                String rightKey = text(root, "rightInputKey");
                List<TypedColumn> left = new ArrayList<>(outputs.getOrDefault(leftKey, List.of()));
                for (TypedColumn c : outputs.getOrDefault(rightKey, List.of())) {
                    left.add(new TypedColumn("r_" + c.name(), c.type()));
                }
                yield left;
            }
            case UNION_ROWS -> {
                List<String> keys = readStringList(root, "inputKeys");
                if (!keys.isEmpty()) {
                    yield new ArrayList<>(outputs.getOrDefault(keys.getFirst(), List.of()));
                }
                yield new ArrayList<>(flatInput);
            }
            case ROW_TO_COLUMN, COLUMN_TO_ROW, MATRIX_TRANSPOSE -> {
                yield List.of(
                        new TypedColumn("(推演列)", "STRING"),
                        new TypedColumn("…", "STRING"));
            }
            default -> new ArrayList<>(flatInput);
        };
    }

    private static List<TypedColumn> project(List<TypedColumn> input, List<String> names) {
        Map<String, TypedColumn> byName = input.stream()
                .collect(Collectors.toMap(TypedColumn::name, c -> c, (a, b) -> a, LinkedHashMap::new));
        List<TypedColumn> out = new ArrayList<>();
        for (String n : names) {
            TypedColumn col = byName.get(n);
            out.add(col != null ? col : new TypedColumn(n, "STRING"));
        }
        return out;
    }

    private List<TypedColumn> loadDatasetColumns(EtlFlowNode node) {
        List<Long> ids = parseDatasetRefs(node.getInputDatasetRefs());
        if (ids.isEmpty()) {
            return List.of();
        }
        List<TypedColumn> cols = new ArrayList<>();
        for (DsDatasetColumn c : datasetService.listColumns(ids.getFirst())) {
            if (StringUtils.hasText(c.getColumnName())) {
                cols.add(new TypedColumn(
                        c.getColumnName().trim(),
                        defaultType(c.getColumnType())));
            }
        }
        return cols;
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

    private static String defaultType(String type) {
        return StringUtils.hasText(type) ? type.trim() : "STRING";
    }

    private static List<EtlSchemaColumnDto> toDto(List<TypedColumn> cols) {
        return cols.stream()
                .map(c -> new EtlSchemaColumnDto(c.name(), c.type()))
                .toList();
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
            EtlFlowNode n = nodeMap.get(key);
            if (n != null) {
                ordered.add(n);
            }
            for (String next : adj.getOrDefault(key, List.of())) {
                indegree.merge(next, -1, Integer::sum);
                if (indegree.get(next) == 0) {
                    queue.add(next);
                }
            }
        }
        return ordered;
    }

    private record TypedColumn(String name, String type) {
    }
}