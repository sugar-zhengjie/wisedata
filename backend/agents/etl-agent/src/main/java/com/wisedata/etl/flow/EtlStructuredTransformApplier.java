package com.wisedata.etl.flow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.enums.EtlNodeType;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.entity.EtlFlowNode;
import com.wisedata.core.datasource.model.ColumnSchema;
import com.wisedata.etl.store.NodeTempDatasetStore;
import com.wisedata.etl.transform.EtlDatasetTransforms;
import com.wisedata.etl.transform.EtlStructuredRowEngine;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 结构化 node_config_json 满足校验时本地直算，跳过 QueryClarifyNormalizeAgent 与 EtlCleanAgent。
 */
public final class EtlStructuredTransformApplier {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private EtlStructuredTransformApplier() {
    }

    public static boolean applyIfStructured(
            EtlNodeType type,
            String nodeConfigJson,
            NodeTempDatasetStore store,
            String storageKey,
            Long jobRunId,
            Map<String, EtlFlowNode> nodeMap,
            EtlFlowNode currentNode) {
        if (!EtlNodeConfigValidator.isStructuredExecutable(type, nodeConfigJson)) {
            return false;
        }
        apply(type, nodeConfigJson, store, storageKey, jobRunId, nodeMap, currentNode);
        return true;
    }

    public static void apply(
            EtlNodeType type,
            String nodeConfigJson,
            NodeTempDatasetStore store,
            String storageKey,
            Long jobRunId,
            Map<String, EtlFlowNode> nodeMap,
            EtlFlowNode currentNode) {
        NodeTempDatasetStore.TempDataset ds = store.get(storageKey);
        if (ds == null) {
            throw new BizException("temp dataset not found");
        }
        try {
            JsonNode root = MAPPER.readTree(nodeConfigJson);
            EtlStructuredRowEngine.RowBatch batch = new EtlStructuredRowEngine.RowBatch(ds.getColumns(), ds.getRows());
            EtlStructuredRowEngine.RowBatch result = switch (type) {
                case SELECT_COLUMNS -> {
                    boolean drop = "drop".equalsIgnoreCase(root.path("mode").asText("keep"));
                    yield EtlStructuredRowEngine.selectColumns(batch, readStringList(root, "columns"), drop);
                }
                case FILTER_ROWS -> EtlStructuredRowEngine.filterRows(
                        batch,
                        root.path("match").asText("ALL"),
                        readConditions(root));
                case DEDUPLICATE -> EtlStructuredRowEngine.deduplicate(
                        batch,
                        readStringList(root, "columns"),
                        "LAST".equalsIgnoreCase(root.path("keep").asText("FIRST")));
                case FILL_NULL -> EtlStructuredRowEngine.fillNull(batch, readFillRules(root));
                case REPLACE_VALUES -> EtlStructuredRowEngine.replaceValues(batch, readReplaceRules(root));
                case GROUP_AGGREGATE -> EtlStructuredRowEngine.groupAggregate(
                        batch, readStringList(root, "groupBy"), readAggregates(root));
                case JOIN -> applyJoin(batch, root, store, jobRunId, nodeMap, currentNode);
                case ROW_TO_COLUMN -> {
                    EtlDatasetTransforms.TransformResult r = EtlDatasetTransforms.pivotRowsToColumns(
                            ds.getColumns(),
                            ds.getRows(),
                            readStringList(root, "rowKeys"),
                            text(root, "pivotColumn"),
                            text(root, "valueColumn"),
                            root.path("aggFunc").asText("SUM"));
                    yield new EtlStructuredRowEngine.RowBatch(r.columns(), r.rows());
                }
                case COLUMN_TO_ROW -> {
                    EtlDatasetTransforms.TransformResult r = EtlDatasetTransforms.unpivotColumnsToRows(
                            ds.getColumns(),
                            ds.getRows(),
                            readStringList(root, "idColumns"),
                            readStringList(root, "valueColumns"),
                            text(root, "attributeColumn"),
                            text(root, "valueColumn"));
                    yield new EtlStructuredRowEngine.RowBatch(r.columns(), r.rows());
                }
                case SORT_ROWS -> {
                    EtlDatasetTransforms.TransformResult r = EtlDatasetTransforms.sortRows(
                            ds.getColumns(), ds.getRows(), readSortKeys(root));
                    yield new EtlStructuredRowEngine.RowBatch(r.columns(), r.rows());
                }
                case MATRIX_TRANSPOSE -> {
                    String headerCol = root.path("headerColumn").asText("");
                    EtlDatasetTransforms.TransformResult r = EtlDatasetTransforms.matrixTranspose(
                            ds.getColumns(),
                            ds.getRows(),
                            StringUtils.hasText(headerCol) ? headerCol.trim() : null);
                    yield new EtlStructuredRowEngine.RowBatch(r.columns(), r.rows());
                }
                case ADD_COLUMN -> EtlStructuredRowEngine.addComputedColumn(
                        batch, text(root, "columnName"), text(root, "expression"));
                case MERGE_COLUMNS -> EtlStructuredRowEngine.mergeColumns(
                        batch,
                        text(root, "newColumn"),
                        readStringList(root, "sourceColumns"),
                        root.path("separator").asText(""));
                case UNION_ROWS -> applyUnion(root, store, jobRunId, nodeMap);
                default -> throw new BizException("unsupported structured transform: " + type);
            };
            store.save(storageKey, result.columns(), result.rows());
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("structured transform failed: " + e.getMessage());
        }
    }

    private static EtlStructuredRowEngine.RowBatch applyJoin(
            EtlStructuredRowEngine.RowBatch left,
            JsonNode root,
            NodeTempDatasetStore store,
            Long jobRunId,
            Map<String, EtlFlowNode> nodeMap,
            EtlFlowNode currentNode) {
        String leftKey = root.path("leftInputKey").asText("");
        String rightKey = root.path("rightInputKey").asText("");
        String leftCol = root.path("leftKeyColumn").asText("");
        String rightCol = root.path("rightKeyColumn").asText("");
        String joinType = root.path("joinType").asText("LEFT");
        EtlFlowNode rightNode = nodeMap.get(rightKey);
        EtlFlowNode leftNode = nodeMap.get(leftKey);
        if (rightNode == null || leftNode == null || jobRunId == null) {
            throw new BizException("JOIN structured config requires valid upstream node keys");
        }
        String leftStorage = store.buildKey(jobRunId, leftNode.getId());
        String rightStorage = store.buildKey(jobRunId, rightNode.getId());
        NodeTempDatasetStore.TempDataset leftDs = store.get(leftStorage);
        NodeTempDatasetStore.TempDataset rightDs = store.get(rightStorage);
        if (leftDs == null || rightDs == null) {
            throw new BizException("JOIN upstream dataset not loaded");
        }
        boolean currentIsLeft = Objects.equals(currentNode.getNodeKey(), leftKey);
        EtlStructuredRowEngine.RowBatch lb = currentIsLeft
                ? left
                : new EtlStructuredRowEngine.RowBatch(leftDs.getColumns(), leftDs.getRows());
        EtlStructuredRowEngine.RowBatch rb = new EtlStructuredRowEngine.RowBatch(rightDs.getColumns(), rightDs.getRows());
        return EtlStructuredRowEngine.join(lb, rb, leftCol, rightCol, joinType);
    }

    private static EtlStructuredRowEngine.RowBatch applyUnion(
            JsonNode root,
            NodeTempDatasetStore store,
            Long jobRunId,
            Map<String, EtlFlowNode> nodeMap) {
        List<String> keys = readStringList(root, "inputKeys");
        if (keys.size() < 2) {
            throw new BizException("UNION_ROWS requires at least two inputKeys");
        }
        List<EtlStructuredRowEngine.RowBatch> batches = new ArrayList<>();
        for (String nodeKey : keys) {
            EtlFlowNode upstream = nodeMap.get(nodeKey);
            if (upstream == null || jobRunId == null) {
                throw new BizException("UNION_ROWS upstream not found: " + nodeKey);
            }
            String storage = store.buildKey(jobRunId, upstream.getId());
            NodeTempDatasetStore.TempDataset ds = store.get(storage);
            if (ds == null) {
                throw new BizException("UNION_ROWS upstream dataset not loaded: " + nodeKey);
            }
            batches.add(new EtlStructuredRowEngine.RowBatch(ds.getColumns(), ds.getRows()));
        }
        return EtlStructuredRowEngine.unionRows(batches);
    }

    private static List<EtlStructuredRowEngine.Condition> readConditions(JsonNode root) {
        JsonNode conditions = root.path("conditions");
        List<EtlStructuredRowEngine.Condition> list = new ArrayList<>();
        if (conditions.isArray()) {
            for (JsonNode c : conditions) {
                String col = c.path("column").asText("");
                if (!StringUtils.hasText(col)) {
                    continue;
                }
                list.add(new EtlStructuredRowEngine.Condition(
                        col.trim(),
                        c.path("operator").asText("="),
                        c.path("value").asText("")));
            }
        }
        return list;
    }

    private static List<EtlStructuredRowEngine.FillRule> readFillRules(JsonNode root) {
        List<EtlStructuredRowEngine.FillRule> rules = new ArrayList<>();
        JsonNode arr = root.path("rules");
        if (arr.isArray()) {
            for (JsonNode r : arr) {
                String col = r.path("column").asText("");
                if (!StringUtils.hasText(col)) {
                    continue;
                }
                rules.add(new EtlStructuredRowEngine.FillRule(
                        col.trim(), r.path("value").asText(""), r.path("fillBlank").asBoolean(true)));
            }
        }
        return rules;
    }

    private static List<EtlStructuredRowEngine.ReplaceRule> readReplaceRules(JsonNode root) {
        List<EtlStructuredRowEngine.ReplaceRule> rules = new ArrayList<>();
        JsonNode arr = root.path("rules");
        if (arr.isArray()) {
            for (JsonNode r : arr) {
                String col = r.path("column").asText("");
                if (!StringUtils.hasText(col)) {
                    continue;
                }
                rules.add(new EtlStructuredRowEngine.ReplaceRule(
                        col.trim(),
                        r.path("from").asText(""),
                        r.path("to").asText(""),
                        r.path("matchBlank").asBoolean(false)));
            }
        }
        return rules;
    }

    private static List<EtlStructuredRowEngine.AggSpec> readAggregates(JsonNode root) {
        List<EtlStructuredRowEngine.AggSpec> list = new ArrayList<>();
        JsonNode aggs = root.path("aggregates");
        if (aggs.isArray()) {
            for (JsonNode a : aggs) {
                String col = a.path("column").asText("*");
                String fn = a.path("fn").asText("count");
                String alias = a.hasNonNull("alias") ? a.path("alias").asText("") : "";
                list.add(new EtlStructuredRowEngine.AggSpec(col, fn, alias));
            }
        }
        return list;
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