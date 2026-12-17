package com.wisedata.etl.flow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.enums.EtlNodeType;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.datasource.model.ColumnSchema;
import com.wisedata.etl.store.NodeTempDatasetStore;
import com.wisedata.etl.transform.EtlDatasetTransforms;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 对支持结构化配置的变换节点直接落库，避免 LLM 偏差。
 */
public final class EtlStructuredTransformApplier {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private EtlStructuredTransformApplier() {
    }

    /**
     * @return true 表示已应用结构化规则，调用方应跳过 Agent
     */
    public static boolean applyIfStructured(
            EtlNodeType type,
            String nodeConfigJson,
            NodeTempDatasetStore store,
            String storageKey) {
        EtlNodePromptComposer.ExecutionMode mode = EtlNodePromptComposer.readExecutionMode(nodeConfigJson);
        if (mode == EtlNodePromptComposer.ExecutionMode.PROMPT_ONLY) {
            return false;
        }
        String structured = EtlNodePromptComposer.formatStructured(type, nodeConfigJson);
        if (!StringUtils.hasText(structured)) {
            return false;
        }
        if (mode == EtlNodePromptComposer.ExecutionMode.MERGED && !isDeterministicType(type)) {
            return false;
        }
        if (!isDeterministicType(type)) {
            return false;
        }
        apply(type, nodeConfigJson, store, storageKey);
        return true;
    }

    private static boolean isDeterministicType(EtlNodeType type) {
        return type == EtlNodeType.ROW_TO_COLUMN
                || type == EtlNodeType.COLUMN_TO_ROW
                || type == EtlNodeType.SORT_ROWS
                || type == EtlNodeType.MATRIX_TRANSPOSE;
    }

    public static void apply(EtlNodeType type, String nodeConfigJson, NodeTempDatasetStore store, String storageKey) {
        NodeTempDatasetStore.TempDataset ds = store.get(storageKey);
        if (ds == null) {
            throw new BizException("temp dataset not found");
        }
        try {
            JsonNode root = MAPPER.readTree(nodeConfigJson);
            EtlDatasetTransforms.TransformResult result = switch (type) {
                case ROW_TO_COLUMN -> EtlDatasetTransforms.pivotRowsToColumns(
                        ds.getColumns(),
                        ds.getRows(),
                        readStringList(root, "rowKeys"),
                        text(root, "pivotColumn"),
                        text(root, "valueColumn"),
                        root.path("aggFunc").asText("SUM"));
                case COLUMN_TO_ROW -> EtlDatasetTransforms.unpivotColumnsToRows(
                        ds.getColumns(),
                        ds.getRows(),
                        readStringList(root, "idColumns"),
                        readStringList(root, "valueColumns"),
                        text(root, "attributeColumn"),
                        text(root, "valueColumn"));
                case SORT_ROWS -> EtlDatasetTransforms.sortRows(
                        ds.getColumns(),
                        ds.getRows(),
                        readSortKeys(root));
                case MATRIX_TRANSPOSE -> {
                    String headerCol = root.path("headerColumn").asText("");
                    yield EtlDatasetTransforms.matrixTranspose(
                            ds.getColumns(),
                            ds.getRows(),
                            StringUtils.hasText(headerCol) ? headerCol.trim() : null);
                }
                default -> throw new BizException("unsupported structured transform: " + type);
            };
            store.save(storageKey, result.columns(), result.rows());
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("structured transform failed: " + e.getMessage());
        }
    }

    private static List<EtlDatasetTransforms.SortKey> readSortKeys(JsonNode root) {
        JsonNode orders = root.path("orders");
        List<EtlDatasetTransforms.SortKey> keys = new ArrayList<>();
        if (orders.isArray()) {
            for (JsonNode o : orders) {
                String col = o.path("column").asText("");
                if (!StringUtils.hasText(col)) {
                    continue;
                }
                boolean desc = "DESC".equalsIgnoreCase(o.path("direction").asText("ASC"));
                keys.add(new EtlDatasetTransforms.SortKey(col, desc));
            }
        }
        return keys;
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
        if (list.isEmpty()) {
            throw new BizException("structured config missing: " + field);
        }
        return list;
    }

    private static String text(JsonNode root, String field) {
        String v = root.path(field).asText("");
        if (!StringUtils.hasText(v)) {
            throw new BizException("structured config missing: " + field);
        }
        return v.trim();
    }
}