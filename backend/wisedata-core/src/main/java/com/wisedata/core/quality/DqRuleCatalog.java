package com.wisedata.core.quality;

import com.wisedata.core.entity.DqCheck;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 质量规则按常见的检查逻辑来分，不照搬某一家产品的模板清单。
 * 已有类型码保持不变，避免已保存的规则失效。
 */
public final class DqRuleCatalog {

    public static final String NULL_RATE = "NULL_RATE";
    public static final String UNIQUENESS = "UNIQUENESS";
    public static final String VALUE_RANGE = "VALUE_RANGE";
    public static final String ROW_COUNT = "ROW_COUNT";
    public static final String ENUM = "ENUM";
    public static final String TIMELINESS = "TIMELINESS";
    public static final String PATTERN = "PATTERN";
    public static final String LENGTH = "LENGTH";
    public static final String COLUMN_RELATION = "COLUMN_RELATION";
    public static final String CONDITIONAL_PRESENT = "CONDITIONAL_PRESENT";
    public static final String NOT_FUTURE = "NOT_FUTURE";
    public static final String NUMERIC = "NUMERIC";
    public static final String ROW_DUPLICATE = "ROW_DUPLICATE";
    public static final String STALE_SHARE = "STALE_SHARE";

    public static final Set<String> PATTERN_PRESETS = Set.of("EMAIL", "MOBILE", "ID_CN", "DATE", "INTEGER");
    public static final Set<String> RELATION_OPS = Set.of("LTE", "GTE", "EQ", "NE");

    private DqRuleCatalog() {
    }

    public static List<Template> templates() {
        List<Template> list = new ArrayList<>();
        list.add(new Template(NULL_RATE, "字段缺失", "完整性",
                "空值和空白都算缺失。上限设为 0 表示这个字段必须有值。",
                List.of("column", "maxRate")));
        list.add(new Template(ROW_COUNT, "数据量", "完整性",
                "行数不能少于下限。填了上限时，也不能多于上限。用来发现没产出、被清空或异常变多。",
                List.of("rowMin", "rowMax")));
        list.add(new Template(UNIQUENESS, "取值不重复", "唯一性",
                "这个字段里，不同取值占全部行的比例。下限 100% 表示每个值只能出现一次，适合单号、主键。",
                List.of("column", "minRate")));
        list.add(new Template(ROW_DUPLICATE, "整行重复", "唯一性",
                "所有字段都相同的行，占全部行的比例不能超过上限。上限 0 表示不允许两条完全一样的记录。",
                List.of("maxRate")));
        list.add(new Template(VALUE_RANGE, "数值边界", "准确性",
                "数值要落在最小值和最大值之间，含边界。空值不算进这条，空值用「字段缺失」。",
                List.of("column", "minValue", "maxValue")));
        list.add(new Template(ENUM, "允许取值", "有效性",
                "非空取值必须属于给定列表。列表之外的新值判为不通过。空值不算进这条。",
                List.of("column", "enumValues")));
        list.add(new Template(PATTERN, "格式约束", "有效性",
                "非空值必须符合选定格式，例如邮箱、手机号、身份证、日期、整数，或一条自定义表达式。空值不算进这条。",
                List.of("column", "pattern")));
        list.add(new Template(LENGTH, "文本长度", "有效性",
                "非空文本的字符数要落在最短和最长之间。至少填一边。空值不算进这条。",
                List.of("column", "lengthMin", "lengthMax")));
        list.add(new Template(NUMERIC, "必须是数", "有效性",
                "非空值里，不能当成数字的占比不能超过上限。上限 0 表示非空值都必须是数字。",
                List.of("column", "maxRate")));
        list.add(new Template(COLUMN_RELATION, "字段关系", "一致性",
                "同一行的两个字段要满足小于等于、大于等于、相等或不相等。任一侧为空则跳过。",
                List.of("column", "relation")));
        list.add(new Template(CONDITIONAL_PRESENT, "条件必填", "一致性",
                "当触发字段属于指定取值时，另一个字段不能空。没有触发到的行不参与。",
                List.of("column", "conditional")));
        list.add(new Template(TIMELINESS, "最新时间", "时效性",
                "这一列里最新的时间，距现在不能超过设定的小时数。用来发现整列停更。",
                List.of("column", "maxLagHours")));
        list.add(new Template(STALE_SHARE, "过期占比", "时效性",
                "早于「现在减去设定小时」的记录，占比不能超过上限。和「最新时间」不同：这里看有多少行已经过期。",
                List.of("column", "maxLagHours", "maxRate")));
        list.add(new Template(NOT_FUTURE, "时间不超前", "时效性",
                "时间不能晚于现在。容差小时填 0 表示一点都不能超前。",
                List.of("column", "futureHours")));
        return list;
    }

    public static Template find(String type) {
        if (type == null) {
            return null;
        }
        String code = type.trim().toUpperCase(Locale.ROOT);
        return templates().stream().filter(t -> t.type().equals(code)).findFirst().orElse(null);
    }

    public static boolean needsColumn(String type) {
        return !ROW_COUNT.equals(type) && !ROW_DUPLICATE.equals(type);
    }

    public static String dimensionOf(String ruleType) {
        Template template = find(ruleType);
        return template == null ? null : template.dimension();
    }

    public static String summarize(DqCheck check) {
        if (check == null || check.getRuleType() == null) {
            return "";
        }
        String col = check.getColumnName() == null ? "" : check.getColumnName();
        String level = "STRONG".equalsIgnoreCase(check.getSeverity()) ? "强规则，不通过将阻断关联的 ETL" : "弱规则，不通过只告警";
        return switch (check.getRuleType()) {
            case NULL_RATE -> "字段「" + col + "」的缺失占比不超过 " + pct(check.getThreshold()) + "。" + level;
            case UNIQUENESS -> "字段「" + col + "」的不重复占比不低于 " + pct(check.getThreshold()) + "。" + level;
            case VALUE_RANGE -> "字段「" + col + "」的值在 "
                    + fmt(check.getMinValue()) + " 到 " + fmt(check.getMaxValue()) + " 之间。" + level;
            case ROW_COUNT -> rowCountSummary(check) + level;
            case ENUM -> "字段「" + col + "」只能取：" + check.getEnumValues() + "。" + level;
            case TIMELINESS -> "字段「" + col + "」最新时间距现在不超过 "
                    + (check.getMaxLagHours() == null ? "?" : check.getMaxLagHours()) + " 小时。" + level;
            case PATTERN -> "字段「" + col + "」要符合格式「" + patternLabel(check.getEnumValues()) + "」。" + level;
            case LENGTH -> "字段「" + col + "」的字符数在 "
                    + fmt(check.getMinValue()) + " 到 " + fmt(check.getMaxValue()) + " 之间。" + level;
            case NUMERIC -> "字段「" + col + "」的非数字占比不超过 " + pct(check.getThreshold()) + "。" + level;
            case COLUMN_RELATION -> relationSummary(check) + level;
            case CONDITIONAL_PRESENT -> conditionalSummary(check) + level;
            case NOT_FUTURE -> "字段「" + col + "」不能晚于现在"
                    + (check.getMaxLagHours() == null || check.getMaxLagHours() == 0
                    ? "。" : "超过 " + check.getMaxLagHours() + " 小时。") + level;
            case ROW_DUPLICATE -> "完全相同的行占比不超过 " + pct(check.getThreshold()) + "。" + level;
            case STALE_SHARE -> "字段「" + col + "」早于现在 "
                    + (check.getMaxLagHours() == null ? "?" : check.getMaxLagHours())
                    + " 小时的行，占比不超过 " + pct(check.getThreshold()) + "。" + level;
            default -> check.getName();
        };
    }

    public static String[] relation(String raw) {
        if (raw == null || !raw.contains("|")) {
            return null;
        }
        int split = raw.indexOf('|');
        String op = raw.substring(0, split).trim().toUpperCase(Locale.ROOT);
        String right = raw.substring(split + 1).trim();
        if (!RELATION_OPS.contains(op) || right.isEmpty()) {
            return null;
        }
        return new String[]{op, right};
    }

    /** 返回 [必填字段, 触发取值原文]。 */
    public static String[] conditional(String raw) {
        if (raw == null || !raw.contains("|")) {
            return null;
        }
        int split = raw.indexOf('|');
        String required = raw.substring(0, split).trim();
        String when = raw.substring(split + 1).trim();
        if (required.isEmpty() || when.isEmpty()) {
            return null;
        }
        return new String[]{required, when};
    }

    public static boolean acceptablePattern(String raw) {
        if (raw == null || raw.isBlank() || raw.length() > 200) {
            return false;
        }
        String code = raw.trim();
        if (PATTERN_PRESETS.contains(code.toUpperCase(Locale.ROOT))) {
            return true;
        }
        try {
            Pattern.compile(code);
            return true;
        } catch (PatternSyntaxException e) {
            return false;
        }
    }

    private static String rowCountSummary(DqCheck check) {
        String min = check.getThreshold() == null ? "?" : strip(check.getThreshold());
        if (check.getMaxValue() == null) {
            return "行数不少于 " + min + "。";
        }
        return "行数在 " + min + " 到 " + strip(check.getMaxValue()) + " 之间。";
    }

    private static String relationSummary(DqCheck check) {
        String[] parts = relation(check.getEnumValues());
        if (parts == null) {
            return "字段关系未配全。";
        }
        String op = switch (parts[0]) {
            case "LTE" -> "小于或等于";
            case "GTE" -> "大于或等于";
            case "EQ" -> "等于";
            default -> "不等于";
        };
        return "字段「" + check.getColumnName() + "」" + op + "「" + parts[1] + "」。";
    }

    private static String conditionalSummary(DqCheck check) {
        String[] parts = conditional(check.getEnumValues());
        if (parts == null) {
            return "条件必填未配全。";
        }
        return "当「" + check.getColumnName() + "」属于 " + parts[1] + " 时，「" + parts[0] + "」不能空。";
    }

    private static String patternLabel(String raw) {
        if (raw == null) {
            return "?";
        }
        return switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case "EMAIL" -> "邮箱";
            case "MOBILE" -> "手机号";
            case "ID_CN" -> "身份证号";
            case "DATE" -> "日期";
            case "INTEGER" -> "整数";
            default -> raw.trim();
        };
    }

    private static String pct(Double v) {
        if (v == null) {
            return "0%";
        }
        return strip(v * 100) + "%";
    }

    private static String fmt(Double v) {
        return v == null ? "不限" : strip(v);
    }

    private static String strip(double v) {
        if (v == Math.rint(v)) {
            return String.valueOf((long) v);
        }
        return String.valueOf(v);
    }

    public record Template(String type, String name, String dimension, String explanation, List<String> fields) {
    }
}
