package com.wisedata.etl.flow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.wisedata.common.enums.EtlNodeType;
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

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * JOIN 后右表列在下游为 {@code r_<name>}，LLM/手工配置常仍写裸列名；保存前按上游可用列自动修正。
 */
@Component
public class EtlFlowJoinColumnRefSanitizer {

    private static final Pattern BRACE_COL = Pattern.compile("\\{([^}]+)}");

    private final ObjectMapper objectMapper;
    private final EtlFlowSchemaLineageComputer schemaLineageComputer;

    public EtlFlowJoinColumnRefSanitizer(ObjectMapper objectMapper, EtlFlowSchemaLineageComputer schemaLineageComputer) {
        this.objectMapper = objectMapper;
        this.schemaLineageComputer = schemaLineageComputer;
    }

    public void rewriteSaveRequest(FlowSaveRequest request) {
        if (request == null || request.getNodes() == null || request.getEdges() == null) {
            return;
        }
        EtlFlowSchemaLineageResponse lineage = schemaLineageComputer.compute(request);
        if (lineage.isCyclic()) {
            return;
        }
        Map<String, FlowNodeRequest> byKey = request.getNodes().stream()
                .filter(n -> StringUtils.hasText(n.getNodeKey()))
                .collect(Collectors.toMap(FlowNodeRequest::getNodeKey, n -> n, (a, b) -> a, java.util.LinkedHashMap::new));
        Map<String, Set<String>> availableByNode = availableInputsByNode(lineage);
        for (EtlNodeSchemaLineageDto view : lineage.getNodes()) {
            FlowNodeRequest n = byKey.get(view.getNodeKey());
            if (n == null || !shouldRewriteNodeType(n.getNodeType())) {
                continue;
            }
            Set<String> available = availableByNode.getOrDefault(n.getNodeKey(), Set.of());
            if (available.isEmpty()) {
                continue;
            }
            n.setNodeConfigJson(rewriteJson(n.getNodeConfigJson(), available));
        }
    }

    public void rewritePersistedNodes(List<EtlFlowNode> nodes, List<EtlFlowEdge> edges) {
        if (nodes == null || edges == null || nodes.isEmpty()) {
            return;
        }
        EtlFlowSchemaLineageResponse lineage = schemaLineageComputer.compute(nodes, edges);
        if (lineage.isCyclic()) {
            return;
        }
        Map<String, EtlFlowNode> byKey = nodes.stream()
                .filter(n -> StringUtils.hasText(n.getNodeKey()))
                .collect(Collectors.toMap(EtlFlowNode::getNodeKey, n -> n, (a, b) -> a, java.util.LinkedHashMap::new));
        Map<String, Set<String>> availableByNode = availableInputsByNode(lineage);
        for (EtlNodeSchemaLineageDto view : lineage.getNodes()) {
            EtlFlowNode n = byKey.get(view.getNodeKey());
            if (n == null || !shouldRewriteNodeType(n.getNodeType())) {
                continue;
            }
            Set<String> available = availableByNode.getOrDefault(n.getNodeKey(), Set.of());
            if (available.isEmpty()) {
                continue;
            }
            n.setNodeConfigJson(rewriteJson(n.getNodeConfigJson(), available));
        }
    }

    private static boolean shouldRewriteNodeType(String nodeType) {
        if (!StringUtils.hasText(nodeType)) {
            return false;
        }
        EtlNodeType type = EtlNodeType.from(nodeType);
        return type != EtlNodeType.JOIN && type != EtlNodeType.INPUT && type != EtlNodeType.OUTPUT;
    }

    private static Map<String, Set<String>> availableInputsByNode(EtlFlowSchemaLineageResponse lineage) {
        return lineage.getNodes().stream()
                .collect(Collectors.toMap(
                        EtlNodeSchemaLineageDto::getNodeKey,
                        EtlFlowJoinColumnRefSanitizer::inputColumnNames,
                        (a, b) -> a,
                        java.util.LinkedHashMap::new));
    }

    private static Set<String> inputColumnNames(EtlNodeSchemaLineageDto node) {
        Set<String> names = new LinkedHashSet<>();
        if (node.getInputs() == null) {
            return names;
        }
        for (EtlUpstreamSchemaDto in : node.getInputs()) {
            if (in.getColumns() == null) {
                continue;
            }
            for (EtlSchemaColumnDto c : in.getColumns()) {
                if (StringUtils.hasText(c.getName())) {
                    names.add(c.getName().trim());
                }
            }
        }
        return names;
    }

    private String rewriteJson(String nodeConfigJson, Set<String> available) {
        if (!StringUtils.hasText(nodeConfigJson)) {
            return nodeConfigJson;
        }
        try {
            JsonNode root = objectMapper.readTree(nodeConfigJson);
            if (!(root instanceof ObjectNode obj)) {
                return nodeConfigJson;
            }
            rewriteObject(obj, available);
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return nodeConfigJson;
        }
    }

    private void rewriteObject(ObjectNode obj, Set<String> available) {
        rewriteStringArray(obj, "columns", available);
        rewriteStringArray(obj, "groupBy", available);
        rewriteStringArray(obj, "sourceColumns", available);
        rewriteStringArray(obj, "rowKeys", available);
        rewriteStringArray(obj, "idColumns", available);
        rewriteStringArray(obj, "valueColumns", available);
        rewriteTextField(obj, "pivotColumn", available);
        rewriteTextField(obj, "valueColumn", available);
        rewriteTextField(obj, "headerColumn", available);
        rewriteRulesArray(obj.path("rules"), available);
        rewriteConditionsArray(obj.path("conditions"), available);
        rewriteOrdersArray(obj.path("orders"), available);
        rewriteAggregatesArray(obj.path("aggregates"), available);
        rewriteExpression(obj, "expression", available);
    }

    private void rewriteStringArray(ObjectNode obj, String field, Set<String> available) {
        JsonNode arr = obj.get(field);
        if (!(arr instanceof ArrayNode array)) {
            return;
        }
        for (int i = array.size() - 1; i >= 0; i--) {
            String fixed = fixColumn(array.get(i).asText(""), available);
            if (!StringUtils.hasText(fixed) || !available.contains(fixed)) {
                array.remove(i);
            } else {
                array.set(i, TextNode.valueOf(fixed));
            }
        }
    }

    private void rewriteTextField(ObjectNode obj, String field, Set<String> available) {
        if (!obj.has(field)) {
            return;
        }
        String fixed = fixColumn(obj.path(field).asText(""), available);
        obj.put(field, fixed);
    }

    private void rewriteRulesArray(JsonNode rules, Set<String> available) {
        if (!(rules instanceof ArrayNode array)) {
            return;
        }
        for (int i = array.size() - 1; i >= 0; i--) {
            JsonNode r = array.get(i);
            if (!(r instanceof ObjectNode o)) {
                continue;
            }
            String col = o.path("column").asText("");
            String fixed = fixColumn(col, available);
            if (!StringUtils.hasText(fixed) || !available.contains(fixed)) {
                array.remove(i);
            } else {
                o.put("column", fixed);
            }
        }
    }

    private void rewriteConditionsArray(JsonNode conditions, Set<String> available) {
        if (!(conditions instanceof ArrayNode array)) {
            return;
        }
        for (int i = array.size() - 1; i >= 0; i--) {
            JsonNode c = array.get(i);
            if (!(c instanceof ObjectNode o)) {
                continue;
            }
            String col = o.path("column").asText("");
            String fixed = fixColumn(col, available);
            if (!StringUtils.hasText(fixed) || !available.contains(fixed)) {
                array.remove(i);
            } else {
                o.put("column", fixed);
            }
        }
    }

    private void rewriteOrdersArray(JsonNode orders, Set<String> available) {
        if (!(orders instanceof ArrayNode array)) {
            return;
        }
        for (int i = array.size() - 1; i >= 0; i--) {
            JsonNode o = array.get(i);
            if (!(o instanceof ObjectNode obj)) {
                continue;
            }
            String fixed = fixColumn(obj.path("column").asText(""), available);
            if (!StringUtils.hasText(fixed) || !available.contains(fixed)) {
                array.remove(i);
            } else {
                obj.put("column", fixed);
            }
        }
    }

    private void rewriteAggregatesArray(JsonNode aggs, Set<String> available) {
        if (!(aggs instanceof ArrayNode array)) {
            return;
        }
        for (int i = array.size() - 1; i >= 0; i--) {
            JsonNode a = array.get(i);
            if (!(a instanceof ObjectNode o)) {
                continue;
            }
            String col = o.path("column").asText("");
            if ("*".equals(col)) {
                continue;
            }
            String fixed = fixColumn(col, available);
            if (!StringUtils.hasText(fixed) || !available.contains(fixed)) {
                array.remove(i);
            } else {
                o.put("column", fixed);
            }
        }
    }

    private void rewriteExpression(ObjectNode obj, String field, Set<String> available) {
        if (!obj.has(field)) {
            return;
        }
        String expr = obj.path(field).asText("");
        if (!StringUtils.hasText(expr)) {
            return;
        }
        Matcher m = BRACE_COL.matcher(expr);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String inner = m.group(1).trim();
            m.appendReplacement(sb, Matcher.quoteReplacement("{" + fixColumn(inner, available) + "}"));
        }
        m.appendTail(sb);
        obj.put(field, sb.toString());
    }

    private static String fixColumn(String column, Set<String> available) {
        return EtlFlowColumnNames.resolvePhysical(column, available);
    }
}