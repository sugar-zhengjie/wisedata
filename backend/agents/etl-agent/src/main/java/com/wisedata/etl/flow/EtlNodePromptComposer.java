package com.wisedata.etl.flow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.enums.EtlNodeType;
import org.springframework.util.StringUtils;

/**
 * 将结构化 node_config_json 与补充说明合并为发给 Agent 的提示词。
 */
public final class EtlNodePromptComposer {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public enum ExecutionMode {
        /** 结构化 + 补充说明；冲突时以结构化为准 */
        MERGED,
        /** 仅结构化规则 */
        STRUCTURED_ONLY,
        /** 仅补充说明（兼容纯自然语言） */
        PROMPT_ONLY
    }

    private EtlNodePromptComposer() {
    }

    public static ExecutionMode readExecutionMode(String nodeConfigJson) {
        if (!StringUtils.hasText(nodeConfigJson)) {
            return ExecutionMode.MERGED;
        }
        try {
            String raw = MAPPER.readTree(nodeConfigJson).path("executionMode").asText("MERGED");
            return switch (raw.toUpperCase()) {
                case "STRUCTURED", "STRUCTURED_ONLY" -> ExecutionMode.STRUCTURED_ONLY;
                case "PROMPT", "PROMPT_ONLY" -> ExecutionMode.PROMPT_ONLY;
                default -> ExecutionMode.MERGED;
            };
        } catch (Exception e) {
            return ExecutionMode.MERGED;
        }
    }

    public static String compose(EtlNodeType type, String nodeConfigJson, String supplement) {
        ExecutionMode mode = readExecutionMode(nodeConfigJson);
        String structured = formatStructured(type, nodeConfigJson);
        String instruction = type.getDefaultInstruction();
        if (instruction == null || instruction.isBlank()) {
            instruction = "按节点类型完成数据加工";
        }

        return switch (mode) {
            case PROMPT_ONLY -> instruction + "\n用户说明：" + (StringUtils.hasText(supplement) ? supplement.trim() : "");
            case STRUCTURED_ONLY -> {
                StringBuilder sb = new StringBuilder();
                if (StringUtils.hasText(structured)) {
                    sb.append("【结构化规则】\n").append(structured).append("\n必须严格按结构化规则执行，不得偏离。\n");
                }
                sb.append(instruction);
                yield sb.toString();
            }
            case MERGED -> {
                StringBuilder sb = new StringBuilder();
                if (StringUtils.hasText(structured)) {
                    sb.append("【结构化规则】\n").append(structured).append('\n');
                    sb.append("冲突处理：若与下文补充说明矛盾，必须以【结构化规则】为准，不得改写关联键、筛选字段或运算符。\n");
                }
                sb.append(instruction);
                if (StringUtils.hasText(supplement)) {
                    sb.append("\n补充说明：").append(supplement.trim());
                }
                yield sb.toString();
            }
        };
    }

    static String formatStructured(EtlNodeType type, String nodeConfigJson) {
        if (!StringUtils.hasText(nodeConfigJson)) {
            return "";
        }
        try {
            JsonNode root = MAPPER.readTree(nodeConfigJson);
            return switch (type) {
                case FILTER_ROWS -> formatFilter(root);
                case JOIN -> formatJoin(root);
                case SELECT_COLUMNS -> formatSelectColumns(root);
                case DEDUPLICATE -> formatDeduplicate(root);
                case GROUP_AGGREGATE -> formatGroupAggregate(root);
                case FILL_NULL -> formatFillNull(root);
                case REPLACE_VALUES -> formatReplaceValues(root);
                case ROW_TO_COLUMN -> formatRowToColumn(root);
                case COLUMN_TO_ROW -> formatColumnToRow(root);
                case SORT_ROWS -> formatSortRows(root);
                case MATRIX_TRANSPOSE -> formatMatrixTranspose(root);
                case ADD_COLUMN -> formatAddColumn(root);
                case MERGE_COLUMNS -> formatMergeColumns(root);
                case UNION_ROWS -> formatUnionRows(root);
                default -> "";
            };
        } catch (Exception e) {
            return "（配置 JSON 解析失败，请检查节点规则表单）";
        }
    }

    private static String formatFilter(JsonNode root) {
        String match = root.path("match").asText("ALL");
        JsonNode conditions = root.path("conditions");
        if (!conditions.isArray() || conditions.isEmpty()) {
            return "";
        }
        String joiner = "ANY".equalsIgnoreCase(match) ? " 或 " : " 且 ";
        StringBuilder line = new StringBuilder("筛选条件（满足").append("ANY".equalsIgnoreCase(match) ? "任一" : "全部").append("）：");
        for (int i = 0; i < conditions.size(); i++) {
            JsonNode c = conditions.get(i);
            if (i > 0) {
                line.append(joiner);
            }
            line.append(c.path("column").asText("?"))
                    .append(' ')
                    .append(c.path("operator").asText("="))
                    .append(' ')
                    .append(c.path("value").asText(""));
        }
        return line.toString();
    }

    private static String formatJoin(JsonNode root) {
        String joinType = root.path("joinType").asText("LEFT");
        String left = root.path("leftInputKey").asText("左表");
        String right = root.path("rightInputKey").asText("右表");
        String leftCol = root.path("leftKeyColumn").asText("");
        String rightCol = root.path("rightKeyColumn").asText("");
        if (!StringUtils.hasText(leftCol) || !StringUtils.hasText(rightCol)) {
            return "";
        }
        return joinType + " JOIN：上游「" + left + "」." + leftCol + " = 上游「" + right + "」." + rightCol
                + "；请严格按此关联键执行 joinDatasets。";
    }

    private static String formatSelectColumns(JsonNode root) {
        JsonNode cols = root.path("columns");
        if (!cols.isArray() || cols.isEmpty()) {
            return "";
        }
        String mode = root.path("mode").asText("keep");
        String names = joinTextArray(cols);
        return ("drop".equalsIgnoreCase(mode) ? "丢弃列：" : "仅保留列：") + names;
    }

    private static String formatDeduplicate(JsonNode root) {
        JsonNode cols = root.path("columns");
        if (!cols.isArray() || cols.isEmpty()) {
            return "";
        }
        String keep = root.path("keep").asText("FIRST");
        return "按列去重：" + joinTextArray(cols) + "；保留策略=" + keep;
    }

    private static String formatGroupAggregate(JsonNode root) {
        JsonNode groupBy = root.path("groupBy");
        JsonNode aggs = root.path("aggregates");
        StringBuilder sb = new StringBuilder();
        if (groupBy.isArray() && !groupBy.isEmpty()) {
            sb.append("分组字段：").append(joinTextArray(groupBy));
        }
        if (aggs.isArray() && !aggs.isEmpty()) {
            if (!sb.isEmpty()) {
                sb.append("；");
            }
            sb.append("聚合：");
            for (int i = 0; i < aggs.size(); i++) {
                JsonNode a = aggs.get(i);
                if (i > 0) {
                    sb.append("，");
                }
                sb.append(a.path("fn").asText("sum")).append('(').append(a.path("column").asText("?")).append(')');
                if (a.hasNonNull("alias") && StringUtils.hasText(a.path("alias").asText())) {
                    sb.append(" AS ").append(a.path("alias").asText());
                }
            }
        }
        return sb.toString();
    }

    private static String formatFillNull(JsonNode root) {
        JsonNode rules = root.path("rules");
        if (!rules.isArray() || rules.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("空值填充：");
        for (int i = 0; i < rules.size(); i++) {
            JsonNode r = rules.get(i);
            if (i > 0) {
                sb.append("；");
            }
            sb.append(r.path("column").asText("?")).append(" → ").append(r.path("value").asText(""));
        }
        return sb.toString();
    }

    private static String formatReplaceValues(JsonNode root) {
        JsonNode rules = root.path("rules");
        if (!rules.isArray() || rules.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("值替换：");
        for (int i = 0; i < rules.size(); i++) {
            JsonNode r = rules.get(i);
            if (i > 0) {
                sb.append("；");
            }
            sb.append(r.path("column").asText("?"))
                    .append(" 将 ").append(r.path("from").asText("?"))
                    .append(" 改为 ").append(r.path("to").asText("?"));
        }
        return sb.toString();
    }

    private static String formatRowToColumn(JsonNode root) {
        JsonNode rowKeys = root.path("rowKeys");
        if (!rowKeys.isArray() || rowKeys.isEmpty()) {
            return "";
        }
        String pivot = root.path("pivotColumn").asText("");
        String value = root.path("valueColumn").asText("");
        if (!StringUtils.hasText(pivot) || !StringUtils.hasText(value)) {
            return "";
        }
        return "行转列：保留键 " + joinTextArray(rowKeys)
                + "；透视列=" + pivot + "；值列=" + value
                + "；聚合=" + root.path("aggFunc").asText("SUM")
                + "；请使用 pivotRowsToColumns。";
    }

    private static String formatColumnToRow(JsonNode root) {
        JsonNode ids = root.path("idColumns");
        JsonNode vals = root.path("valueColumns");
        if (!ids.isArray() || ids.isEmpty() || !vals.isArray() || vals.isEmpty()) {
            return "";
        }
        return "列转行：标识列 " + joinTextArray(ids)
                + "；熔化列 " + joinTextArray(vals)
                + "；属性列=" + root.path("attributeColumn").asText("attribute")
                + "；值列=" + root.path("valueColumn").asText("value")
                + "；请使用 unpivotColumnsToRows。";
    }

    private static String formatSortRows(JsonNode root) {
        JsonNode orders = root.path("orders");
        if (!orders.isArray() || orders.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("排序：");
        for (int i = 0; i < orders.size(); i++) {
            JsonNode o = orders.get(i);
            if (i > 0) {
                sb.append("，");
            }
            sb.append(o.path("column").asText("?"))
                    .append(' ')
                    .append(o.path("direction").asText("ASC"));
        }
        sb.append("；请使用 sortRows。");
        return sb.toString();
    }

    private static String formatMatrixTranspose(JsonNode root) {
        String header = root.path("headerColumn").asText("");
        if (!StringUtils.hasText(header)) {
            return "矩阵转置：按行序号展开为新列；请使用 matrixTranspose。";
        }
        return "矩阵转置：动态列标题字段=" + header + "；请使用 matrixTranspose。";
    }

    private static String formatAddColumn(JsonNode root) {
        String name = root.path("columnName").asText("");
        String expr = root.path("expression").asText("");
        if (!StringUtils.hasText(name) || !StringUtils.hasText(expr)) {
            return "";
        }
        return "新增列 " + name + " = " + expr + "；请使用 addComputedColumn。";
    }

    private static String formatMergeColumns(JsonNode root) {
        String newCol = root.path("newColumn").asText("");
        JsonNode sources = root.path("sourceColumns");
        if (!StringUtils.hasText(newCol) || !sources.isArray() || sources.isEmpty()) {
            return "";
        }
        String sep = root.path("separator").asText("");
        return "合并列 " + joinTextArray(sources) + " → " + newCol
                + (StringUtils.hasText(sep) ? "（分隔符=" + sep + "）" : "")
                + "；请使用 mergeColumns。";
    }

    private static String formatUnionRows(JsonNode root) {
        JsonNode keys = root.path("inputKeys");
        if (!keys.isArray() || keys.size() < 2) {
            return "";
        }
        StringBuilder sb = new StringBuilder("纵向合并上游：");
        for (int i = 0; i < keys.size(); i++) {
            if (i > 0) {
                sb.append("、");
            }
            sb.append(keys.get(i).asText());
        }
        sb.append("；请使用 unionRows。");
        return sb.toString();
    }

    private static String joinTextArray(JsonNode array) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < array.size(); i++) {
            if (i > 0) {
                sb.append("、");
            }
            sb.append(array.get(i).asText());
        }
        return sb.toString();
    }
}