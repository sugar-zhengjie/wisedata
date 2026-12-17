package com.wisedata.core.quality;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DqCheck;
import com.wisedata.core.entity.DsDatasetColumn;
import com.wisedata.core.model.AiModelRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 把一段中文质量要求解析成结构化规则。解析不出任何合法规则时返回空列表，调用方不得写入。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class QualityRuleAiService {

    private static final String SYSTEM = """
            你是数据质量规则解析器。只输出一个 JSON 对象，不要 Markdown，不要解释。
            根据用户描述，为给定字段生成质量规则。
            ruleType 只能是 NULL_RATE、ROW_COUNT、UNIQUENESS、ROW_DUPLICATE、VALUE_RANGE、ENUM、PATTERN、LENGTH、NUMERIC、COLUMN_RELATION、CONDITIONAL_PRESENT、TIMELINESS、STALE_SHARE、NOT_FUTURE。
            columnName 必须使用字段清单里的 columnName。ROW_COUNT 和 ROW_DUPLICATE 的 columnName 用空字符串。
            比例类 threshold 一律是 0 到 1 的小数，不是百分数。
            NULL_RATE：缺失（空值或空白）占比上限，不允许缺失填 0。
            UNIQUENESS：不重复占比下限，必须唯一填 1。
            ROW_DUPLICATE：整行完全相同的占比上限，不允许重复行填 0。
            VALUE_RANGE：数值闭区间，填 minValue、maxValue，至少一边。
            LENGTH：字符数闭区间，填 minValue、maxValue，至少一边。
            ROW_COUNT：threshold 是最少行数，maxValue 是可选的最多行数。
            ENUM：enumValues 用英文逗号分隔允许值。
            PATTERN：enumValues 只能是 EMAIL、MOBILE、ID_CN、DATE、INTEGER，或一条正则。
            NUMERIC：非数字占比上限，必须是数填 0。
            COLUMN_RELATION：enumValues 写成「运算符|右侧字段 columnName」，运算符只能是 LTE、GTE、EQ、NE。columnName 是左侧字段。
            CONDITIONAL_PRESENT：enumValues 写成「必填字段 columnName|触发值1,触发值2」。columnName 是触发字段。
            TIMELINESS：maxLagHours 是最新时间允许落后的小时数。
            STALE_SHARE：maxLagHours 是超过多少小时算过期，threshold 是过期行占比上限。
            NOT_FUTURE：maxLagHours 是允许超前的小时数，不能超前填 0。
            severity：会影响下游、必须拦住的用 STRONG，只需要通知的用 WEAK。
            描述里没有可执行的字段和质量标准时，输出 {"rules":[]}。
            格式：{"rules":[{"name":"","ruleType":"","columnName":"","severity":"WEAK","threshold":null,"minValue":null,"maxValue":null,"enumValues":"","maxLagHours":null}]}
            """;

    private final AiModelRegistry aiModelRegistry;
    private final DatasetService datasetService;
    private final ObjectMapper objectMapper;

    public List<DqCheck> draft(Long datasetId, String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        List<DsDatasetColumn> columns = datasetService.listColumns(datasetId);
        if (columns.isEmpty()) {
            return List.of();
        }
        String raw;
        try {
            String user = "字段清单：\n" + columnLines(columns) + "\n\n用户描述：\n" + text.trim();
            raw = aiModelRegistry.getChatModel()
                    .call(new Prompt(List.of(new SystemMessage(SYSTEM), new UserMessage(user))))
                    .getResult().getOutput().getText();
        } catch (Exception e) {
            log.warn("quality rule AI draft failed: {}", e.getMessage());
            return List.of();
        }
        return sanitize(raw, columns);
    }

    List<DqCheck> sanitize(String raw, List<DsDatasetColumn> columns) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return List.of();
        }
        try {
            JsonNode root = objectMapper.readTree(raw.substring(start, end + 1));
            JsonNode rules = root.has("rules") ? root.get("rules") : root;
            if (!rules.isArray()) {
                return List.of();
            }
            List<DqCheck> out = new ArrayList<>();
            for (JsonNode node : rules) {
                DqCheck check = toCheck(node, columns);
                if (check != null) {
                    out.add(check);
                }
            }
            return out;
        } catch (Exception e) {
            log.warn("quality rule AI json rejected: {}", e.getMessage());
            return List.of();
        }
    }

    private DqCheck toCheck(JsonNode node, List<DsDatasetColumn> columns) {
        String type = text(node, "ruleType");
        if (DqRuleCatalog.find(type) == null) {
            return null;
        }
        type = type.toUpperCase(Locale.ROOT);
        String column = resolveColumn(text(node, "columnName"), columns);
        if (DqRuleCatalog.needsColumn(type) && column == null) {
            return null;
        }
        DqCheck check = new DqCheck();
        check.setRuleType(type);
        check.setColumnName(column);
        check.setSeverity(severity(text(node, "severity")));
        check.setEnabled(true);
        check.setThreshold(number(node, "threshold"));
        check.setMinValue(number(node, "minValue"));
        check.setMaxValue(number(node, "maxValue"));
        check.setEnumValues(blankToNull(text(node, "enumValues")));
        Integer lag = integer(node, "maxLagHours");
        check.setMaxLagHours(lag);
        if (!bindExtraColumns(check, columns)) {
            return null;
        }
        if (check.getMinValue() != null && check.getMaxValue() != null && check.getMinValue() > check.getMaxValue()) {
            return null;
        }
        if (!complete(check)) {
            return null;
        }
        String name = text(node, "name");
        TemplateName.fill(check, name);
        return check;
    }

    private boolean bindExtraColumns(DqCheck check, List<DsDatasetColumn> columns) {
        if (DqRuleCatalog.COLUMN_RELATION.equals(check.getRuleType())) {
            String[] parts = DqRuleCatalog.relation(check.getEnumValues());
            if (parts == null) {
                return false;
            }
            String right = resolveColumn(parts[1], columns);
            if (right == null || right.equals(check.getColumnName())) {
                return false;
            }
            check.setEnumValues(parts[0] + "|" + right);
            return true;
        }
        if (DqRuleCatalog.CONDITIONAL_PRESENT.equals(check.getRuleType())) {
            String[] parts = DqRuleCatalog.conditional(check.getEnumValues());
            if (parts == null) {
                return false;
            }
            String required = resolveColumn(parts[0], columns);
            if (required == null || required.equals(check.getColumnName())) {
                return false;
            }
            check.setEnumValues(required + "|" + parts[1]);
            return true;
        }
        if (DqRuleCatalog.PATTERN.equals(check.getRuleType())) {
            return DqRuleCatalog.acceptablePattern(check.getEnumValues());
        }
        return true;
    }

    private static boolean complete(DqCheck check) {
        return switch (check.getRuleType()) {
            case DqRuleCatalog.NULL_RATE, DqRuleCatalog.NUMERIC, DqRuleCatalog.ROW_DUPLICATE ->
                    inUnit(check.getThreshold() == null ? 0d : check.getThreshold());
            case DqRuleCatalog.UNIQUENESS -> inUnit(check.getThreshold() == null ? 1d : check.getThreshold());
            case DqRuleCatalog.VALUE_RANGE, DqRuleCatalog.LENGTH ->
                    check.getMinValue() != null || check.getMaxValue() != null;
            case DqRuleCatalog.ROW_COUNT -> check.getThreshold() != null && check.getThreshold() > 0
                    && (check.getMaxValue() == null || check.getMaxValue() >= check.getThreshold());
            case DqRuleCatalog.ENUM -> check.getEnumValues() != null;
            case DqRuleCatalog.PATTERN -> DqRuleCatalog.acceptablePattern(check.getEnumValues());
            case DqRuleCatalog.COLUMN_RELATION -> DqRuleCatalog.relation(check.getEnumValues()) != null;
            case DqRuleCatalog.CONDITIONAL_PRESENT -> DqRuleCatalog.conditional(check.getEnumValues()) != null;
            case DqRuleCatalog.TIMELINESS -> check.getMaxLagHours() != null && check.getMaxLagHours() > 0;
            case DqRuleCatalog.STALE_SHARE -> check.getMaxLagHours() != null && check.getMaxLagHours() > 0
                    && inUnit(check.getThreshold() == null ? 0d : check.getThreshold());
            case DqRuleCatalog.NOT_FUTURE -> check.getMaxLagHours() == null || check.getMaxLagHours() >= 0;
            default -> false;
        };
    }

    private static boolean inUnit(double v) {
        return v >= 0 && v <= 1;
    }

    private static String resolveColumn(String raw, List<DsDatasetColumn> columns) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String t = raw.trim();
        for (DsDatasetColumn column : columns) {
            if (t.equalsIgnoreCase(column.getColumnName())) {
                return column.getColumnName();
            }
            if (column.getColumnAlias() != null && t.equalsIgnoreCase(column.getColumnAlias())) {
                return column.getColumnName();
            }
        }
        return null;
    }

    private static String columnLines(List<DsDatasetColumn> columns) {
        StringBuilder sb = new StringBuilder();
        for (DsDatasetColumn column : columns) {
            sb.append("- columnName=").append(column.getColumnName());
            if (column.getColumnAlias() != null && !column.getColumnAlias().isBlank()) {
                sb.append(" 别名=").append(column.getColumnAlias());
            }
            if (column.getColumnType() != null) {
                sb.append(" 类型=").append(column.getColumnType());
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private static String severity(String raw) {
        return raw != null && raw.equalsIgnoreCase("STRONG") ? "STRONG" : "WEAK";
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.get(field);
        if (v == null || v.isNull()) {
            return null;
        }
        String s = v.asText();
        return s == null || s.isBlank() || "null".equals(s) ? null : s.trim();
    }

    private static Double number(JsonNode node, String field) {
        JsonNode v = node.get(field);
        if (v == null || v.isNull() || (v.isTextual() && v.asText().isBlank())) {
            return null;
        }
        if (v.isNumber()) {
            return v.asDouble();
        }
        try {
            return Double.parseDouble(v.asText().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer integer(JsonNode node, String field) {
        Double n = number(node, field);
        return n == null ? null : n.intValue();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    /** 补上默认阈值和中文名称，供 AI 结果与手工保存共用。 */
    public static final class TemplateName {
        private TemplateName() {
        }

        public static void fill(DqCheck check, String preferredName) {
            if (check.getThreshold() == null && (
                    DqRuleCatalog.NULL_RATE.equals(check.getRuleType())
                            || DqRuleCatalog.NUMERIC.equals(check.getRuleType())
                            || DqRuleCatalog.ROW_DUPLICATE.equals(check.getRuleType())
                            || DqRuleCatalog.STALE_SHARE.equals(check.getRuleType()))) {
                check.setThreshold(0d);
            }
            if (DqRuleCatalog.UNIQUENESS.equals(check.getRuleType()) && check.getThreshold() == null) {
                check.setThreshold(1d);
            }
            if (DqRuleCatalog.NOT_FUTURE.equals(check.getRuleType()) && check.getMaxLagHours() == null) {
                check.setMaxLagHours(0);
            }
            if (preferredName != null && !preferredName.isBlank()) {
                check.setName(preferredName.trim());
                return;
            }
            var template = DqRuleCatalog.find(check.getRuleType());
            String label = template != null ? template.name() : check.getRuleType();
            if (check.getColumnName() != null) {
                check.setName(check.getColumnName() + " · " + label);
            } else {
                check.setName(label);
            }
        }
    }
}
