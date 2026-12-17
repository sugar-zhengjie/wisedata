package com.wisedata.etl.flow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.enums.EtlNodeType;
import com.wisedata.common.exception.BizException;
import org.springframework.util.StringUtils;

/**
 * 保存流程时校验节点结构化配置与执行模式是否一致。
 */
public final class EtlNodeConfigValidator {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private EtlNodeConfigValidator() {
    }

    public static void validate(String nodeKey, String nodeName, EtlNodeType type,
                                String nodeConfigJson, String prompt) {
        if (!type.isTransform()) {
            return;
        }
        EtlNodePromptComposer.ExecutionMode mode = EtlNodePromptComposer.readExecutionMode(nodeConfigJson);
        String label = StringUtils.hasText(nodeName) ? nodeName + " (" + nodeKey + ")" : nodeKey;

        switch (mode) {
            case PROMPT_ONLY -> {
                if (!StringUtils.hasText(prompt)) {
                    throw new BizException("节点「" + label + "」执行模式为「仅补充说明」，请填写补充说明");
                }
                return;
            }
            case STRUCTURED_ONLY -> validateStructured(label, type, nodeConfigJson, true);
            case MERGED -> {
                String structured = EtlNodePromptComposer.formatStructured(type, nodeConfigJson);
                if (StringUtils.hasText(structured)) {
                    validateStructured(label, type, nodeConfigJson, true);
                } else if (!StringUtils.hasText(prompt)) {
                    throw new BizException("节点「" + label + "」请配置结构化规则或填写补充说明（至少一项）");
                }
            }
        }
    }

    private static void validateStructured(String label, EtlNodeType type, String nodeConfigJson, boolean required) {
        if (!StringUtils.hasText(nodeConfigJson)) {
            if (required) {
                throw new BizException("节点「" + label + "」缺少结构化规则配置");
            }
            return;
        }
        try {
            JsonNode root = MAPPER.readTree(nodeConfigJson);
            switch (type) {
                case FILTER_ROWS -> {
                    JsonNode conditions = root.path("conditions");
                    if (!conditions.isArray() || conditions.isEmpty()) {
                        throw missing(label, "至少一条筛选条件");
                    }
                    for (JsonNode c : conditions) {
                        if (!StringUtils.hasText(c.path("column").asText())) {
                            throw missing(label, "筛选条件中的字段名");
                        }
                    }
                }
                case JOIN -> {
                    requireText(root, "leftKeyColumn", label, "左表关联字段");
                    requireText(root, "rightKeyColumn", label, "右表关联字段");
                    requireText(root, "leftInputKey", label, "左表上游");
                    requireText(root, "rightInputKey", label, "右表上游");
                }
                case SELECT_COLUMNS -> requireNonEmptyArray(root, "columns", label, "列名");
                case DEDUPLICATE -> requireNonEmptyArray(root, "columns", label, "去重字段");
                case GROUP_AGGREGATE -> {
                    requireNonEmptyArray(root, "groupBy", label, "分组字段");
                    JsonNode aggs = root.path("aggregates");
                    if (!aggs.isArray() || aggs.isEmpty()) {
                        throw missing(label, "至少一条聚合指标");
                    }
                }
                case FILL_NULL, REPLACE_VALUES -> {
                    JsonNode rules = root.path("rules");
                    if (!rules.isArray() || rules.isEmpty()) {
                        throw missing(label, "至少一条规则");
                    }
                }
                case ROW_TO_COLUMN -> {
                    requireNonEmptyArray(root, "rowKeys", label, "行键字段");
                    requireText(root, "pivotColumn", label, "透视列");
                    requireText(root, "valueColumn", label, "值列");
                }
                case COLUMN_TO_ROW -> {
                    requireNonEmptyArray(root, "idColumns", label, "标识列");
                    requireNonEmptyArray(root, "valueColumns", label, "待熔化列");
                }
                case SORT_ROWS -> {
                    JsonNode orders = root.path("orders");
                    if (!orders.isArray() || orders.isEmpty()) {
                        throw missing(label, "至少一条排序字段");
                    }
                    for (JsonNode o : orders) {
                        if (!StringUtils.hasText(o.path("column").asText())) {
                            throw missing(label, "排序字段名");
                        }
                    }
                }
                case MATRIX_TRANSPOSE -> {
                    // headerColumn 可选
                }
                default -> {
                }
            }
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("节点「" + label + "」结构化配置 JSON 无效");
        }
    }

    private static void requireText(JsonNode root, String field, String label, String hint) {
        if (!StringUtils.hasText(root.path(field).asText())) {
            throw missing(label, hint);
        }
    }

    private static void requireNonEmptyArray(JsonNode root, String field, String label, String hint) {
        JsonNode arr = root.path(field);
        if (!arr.isArray() || arr.isEmpty() || !StringUtils.hasText(arr.get(0).asText())) {
            throw missing(label, hint);
        }
    }

    private static BizException missing(String label, String hint) {
        return new BizException("节点「" + label + "」结构化规则不完整：需要配置「" + hint + "」");
    }
}