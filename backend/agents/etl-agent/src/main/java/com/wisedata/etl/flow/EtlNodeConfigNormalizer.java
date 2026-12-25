package com.wisedata.etl.flow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wisedata.common.enums.EtlNodeType;
import com.wisedata.etl.flow.dto.FlowNodeRequest;
import com.wisedata.etl.flow.dto.FlowSaveRequest;
import org.springframework.util.StringUtils;

/**
 * AI 构图落库前为缺失的 nodeConfigJson 填入与前端一致的 STRUCTURED 骨架，避免全量替换时被严格校验挡住。
 */
public final class EtlNodeConfigNormalizer {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private EtlNodeConfigNormalizer() {
    }

    public static void applyDefaults(FlowSaveRequest graph) {
        if (graph == null || graph.getNodes() == null) {
            return;
        }
        for (FlowNodeRequest n : graph.getNodes()) {
            if (n.getNodeType() == null) {
                continue;
            }
            EtlNodeType type;
            try {
                type = EtlNodeType.from(n.getNodeType());
            } catch (Exception e) {
                continue;
            }
            if (!type.isTransform()) {
                continue;
            }
            n.setNodeConfigJson(mergeDefaults(type, n.getNodeConfigJson()));
        }
    }

    private static String mergeDefaults(EtlNodeType type, String existing) {
        try {
            ObjectNode root = StringUtils.hasText(existing) && !"{}".equals(existing.trim())
                    ? (ObjectNode) MAPPER.readTree(existing)
                    : MAPPER.createObjectNode();
            if (!root.has("executionMode")) {
                root.put("executionMode", "STRUCTURED");
            }
            switch (type) {
                case SELECT_COLUMNS -> {
                    if (!root.has("mode")) {
                        root.put("mode", "keep");
                    }
                    if (!root.has("columns") || !root.get("columns").isArray() || root.get("columns").isEmpty()) {
                        root.putArray("columns").add("");
                    }
                }
                case FILTER_ROWS -> {
                    if (!root.has("match")) {
                        root.put("match", "ALL");
                    }
                    JsonNode cond = root.get("conditions");
                    if (cond == null || !cond.isArray() || cond.isEmpty()) {
                        var c = root.putArray("conditions").addObject();
                        c.put("column", "");
                        c.put("operator", "=");
                        c.put("value", "");
                    }
                }
                case DEDUPLICATE -> {
                    if (!root.has("keep")) {
                        root.put("keep", "FIRST");
                    }
                    if (!root.has("columns") || !root.get("columns").isArray() || root.get("columns").isEmpty()) {
                        root.putArray("columns").add("");
                    }
                }
                case GROUP_AGGREGATE -> {
                    if (!root.has("groupBy") || !root.get("groupBy").isArray() || root.get("groupBy").isEmpty()) {
                        root.putArray("groupBy").add("");
                    }
                    if (!root.has("aggregates") || !root.get("aggregates").isArray() || root.get("aggregates").isEmpty()) {
                        var a = root.putArray("aggregates").addObject();
                        a.put("column", "*");
                        a.put("fn", "count");
                        a.put("alias", "cnt");
                    }
                }
                case FILL_NULL -> {
                    if (!root.has("rules") || !root.get("rules").isArray() || root.get("rules").isEmpty()) {
                        var r = root.putArray("rules").addObject();
                        r.put("column", "");
                        r.put("value", "");
                        r.put("fillBlank", true);
                    }
                }
                case REPLACE_VALUES -> {
                    if (!root.has("rules") || !root.get("rules").isArray() || root.get("rules").isEmpty()) {
                        var r = root.putArray("rules").addObject();
                        r.put("column", "");
                        r.put("from", "");
                        r.put("to", "");
                    }
                }
                case JOIN -> {
                    putIfBlank(root, "joinType", "LEFT");
                    putIfBlank(root, "leftInputKey", "");
                    putIfBlank(root, "rightInputKey", "");
                    putIfBlank(root, "leftKeyColumn", "");
                    putIfBlank(root, "rightKeyColumn", "");
                }
                case ADD_COLUMN -> {
                    putIfBlank(root, "columnName", "");
                    putIfBlank(root, "expression", "");
                }
                case MERGE_COLUMNS -> {
                    putIfBlank(root, "newColumn", "");
                    putIfBlank(root, "separator", "");
                    if (!root.has("sourceColumns") || !root.get("sourceColumns").isArray()) {
                        root.putArray("sourceColumns").add("");
                    }
                }
                default -> {
                }
            }
            return MAPPER.writeValueAsString(root);
        } catch (Exception e) {
            return existing;
        }
    }

    private static void putIfBlank(ObjectNode root, String field, String value) {
        if (!root.has(field) || !StringUtils.hasText(root.path(field).asText())) {
            root.put(field, value);
        }
    }
}