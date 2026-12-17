package com.wisedata.core.quality;

import com.wisedata.core.datasource.model.QueryResult;
import com.wisedata.core.entity.DqCheck;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** 按中文模板对一次采样计算通过与否。 */
public final class DqCheckEvaluator {

    private DqCheckEvaluator() {
    }

    public static Result evaluate(DqCheck check, QueryResult preview, Long registeredRows, LocalDateTime now) {
        String type = check.getRuleType() == null ? "" : check.getRuleType().toUpperCase(Locale.ROOT);
        List<Map<String, Object>> rows = preview != null && preview.getRows() != null ? preview.getRows() : List.of();
        return switch (type) {
            case DqRuleCatalog.NULL_RATE -> nullRate(check, rows);
            case DqRuleCatalog.UNIQUENESS -> uniqueness(check, rows);
            case DqRuleCatalog.VALUE_RANGE -> valueRange(check, rows);
            case DqRuleCatalog.ROW_COUNT -> rowCount(check, rows, registeredRows);
            case DqRuleCatalog.ENUM -> enumValues(check, rows);
            case DqRuleCatalog.TIMELINESS -> timeliness(check, rows, now);
            case DqRuleCatalog.PATTERN -> pattern(check, rows);
            case DqRuleCatalog.LENGTH -> length(check, rows);
            case DqRuleCatalog.COLUMN_RELATION -> columnRelation(check, rows);
            case DqRuleCatalog.CONDITIONAL_PRESENT -> conditionalPresent(check, rows);
            case DqRuleCatalog.NOT_FUTURE -> notFuture(check, rows, now);
            case DqRuleCatalog.NUMERIC -> numeric(check, rows);
            case DqRuleCatalog.ROW_DUPLICATE -> rowDuplicate(check, rows);
            case DqRuleCatalog.STALE_SHARE -> staleShare(check, rows, now);
            default -> Result.fail(0, "未知的质量类型");
        };
    }

    private static Result nullRate(DqCheck check, List<Map<String, Object>> rows) {
        if (rows.isEmpty()) {
            return Result.fail(0, "没有采样行，无法计算空值率");
        }
        long nulls = rows.stream().filter(r -> isBlank(r.get(check.getColumnName()))).count();
        double rate = (double) nulls / rows.size();
        double limit = check.getThreshold() != null ? check.getThreshold() : 0d;
        boolean pass = rate <= limit + 1e-9;
        String detail = "空值率 " + percent(rate) + "，标准不超过 " + percent(limit);
        return pass ? Result.pass(rate, detail) : Result.fail(rate, detail);
    }

    private static Result uniqueness(DqCheck check, List<Map<String, Object>> rows) {
        if (rows.isEmpty()) {
            return Result.fail(0, "没有采样行，无法计算唯一性");
        }
        Set<String> seen = new HashSet<>();
        for (Map<String, Object> row : rows) {
            Object v = row.get(check.getColumnName());
            seen.add(v == null ? "\0" : String.valueOf(v));
        }
        double rate = (double) seen.size() / rows.size();
        double floor = check.getThreshold() != null ? check.getThreshold() : 1d;
        boolean pass = rate + 1e-9 >= floor;
        String detail = "唯一占比 " + percent(rate) + "，标准不低于 " + percent(floor);
        return pass ? Result.pass(rate, detail) : Result.fail(rate, detail);
    }

    private static Result valueRange(DqCheck check, List<Map<String, Object>> rows) {
        int numeric = 0;
        int bad = 0;
        Double min = check.getMinValue();
        Double max = check.getMaxValue();
        for (Map<String, Object> row : rows) {
            Double n = asNumber(row.get(check.getColumnName()));
            if (n == null) {
                continue;
            }
            numeric++;
            if ((min != null && n < min) || (max != null && n > max)) {
                bad++;
            }
        }
        if (numeric == 0) {
            return Result.fail(0, "字段「" + check.getColumnName() + "」没有可比较的数值");
        }
        double rate = (double) bad / numeric;
        String detail = "超出范围 " + bad + "/" + numeric + "，允许区间 "
                + (min == null ? "不限" : min) + " ~ " + (max == null ? "不限" : max);
        return bad == 0 ? Result.pass(rate, detail) : Result.fail(rate, detail);
    }

    private static Result rowCount(DqCheck check, List<Map<String, Object>> rows, Long registeredRows) {
        double actual = registeredRows != null ? registeredRows : rows.size();
        double floor = check.getThreshold() != null ? check.getThreshold() : 1d;
        boolean aboveFloor = actual + 1e-9 >= floor;
        boolean underCeiling = check.getMaxValue() == null || actual <= check.getMaxValue() + 1e-9;
        String ceiling = check.getMaxValue() == null ? "" : "，不多于 " + check.getMaxValue().longValue();
        String detail = "行数 " + (long) actual + "，标准不少于 " + (long) floor + ceiling;
        return aboveFloor && underCeiling ? Result.pass(actual, detail) : Result.fail(actual, detail);
    }

    private static Result enumValues(DqCheck check, List<Map<String, Object>> rows) {
        Set<String> allowed = splitEnum(check.getEnumValues());
        if (allowed.isEmpty()) {
            return Result.fail(0, "没有配置允许取值");
        }
        int checked = 0;
        int bad = 0;
        for (Map<String, Object> row : rows) {
            Object v = row.get(check.getColumnName());
            if (isBlank(v)) {
                continue;
            }
            checked++;
            if (!allowed.contains(String.valueOf(v).trim())) {
                bad++;
            }
        }
        if (checked == 0) {
            return Result.fail(0, "字段「" + check.getColumnName() + "」没有可核对的取值");
        }
        String detail = "非法取值 " + bad + "/" + checked + "，允许：" + String.join("、", allowed);
        return bad == 0 ? Result.pass(0, detail) : Result.fail(bad, detail);
    }

    private static Result timeliness(DqCheck check, List<Map<String, Object>> rows, LocalDateTime now) {
        LocalDateTime latest = null;
        for (Map<String, Object> row : rows) {
            LocalDateTime t = asTime(row.get(check.getColumnName()));
            if (t != null && (latest == null || t.isAfter(latest))) {
                latest = t;
            }
        }
        if (latest == null) {
            return Result.fail(0, "字段「" + check.getColumnName() + "」没有可识别的时间");
        }
        int limit = check.getMaxLagHours() != null ? check.getMaxLagHours() : 24;
        long hours = Duration.between(latest, now == null ? LocalDateTime.now() : now).toHours();
        boolean pass = hours <= limit;
        String detail = "最新时间 " + latest + "，距现在 " + hours + " 小时，标准不超过 " + limit + " 小时";
        return pass ? Result.pass(hours, detail) : Result.fail(hours, detail);
    }

    private static Result pattern(DqCheck check, List<Map<String, Object>> rows) {
        String spec = check.getEnumValues() == null ? "" : check.getEnumValues().trim();
        Pattern compiled = compiledPattern(spec);
        if (compiled == null && !"DATE".equalsIgnoreCase(spec) && !"ID_CN".equalsIgnoreCase(spec)) {
            return Result.fail(0, "格式表达式无法识别");
        }
        int checked = 0;
        int bad = 0;
        for (Map<String, Object> row : rows) {
            Object value = row.get(check.getColumnName());
            if (isBlank(value)) {
                continue;
            }
            checked++;
            if (!matchesPattern(spec, compiled, String.valueOf(value).trim())) {
                bad++;
            }
        }
        if (checked == 0) {
            return Result.fail(0, "字段「" + check.getColumnName() + "」没有可核对的取值");
        }
        String detail = "格式不符 " + bad + "/" + checked;
        return bad == 0 ? Result.pass(0, detail) : Result.fail(bad, detail);
    }

    private static Result length(DqCheck check, List<Map<String, Object>> rows) {
        Double min = check.getMinValue();
        Double max = check.getMaxValue();
        int checked = 0;
        int bad = 0;
        for (Map<String, Object> row : rows) {
            Object value = row.get(check.getColumnName());
            if (isBlank(value)) {
                continue;
            }
            checked++;
            int size = String.valueOf(value).trim().codePointCount(0, String.valueOf(value).trim().length());
            if ((min != null && size < min) || (max != null && size > max)) {
                bad++;
            }
        }
        if (checked == 0) {
            return Result.fail(0, "字段「" + check.getColumnName() + "」没有可核对的文本");
        }
        String detail = "长度越界 " + bad + "/" + checked + "，允许 "
                + (min == null ? "不限" : min.intValue()) + " ~ " + (max == null ? "不限" : max.intValue()) + " 个字符";
        return bad == 0 ? Result.pass(0, detail) : Result.fail(bad, detail);
    }

    private static Result columnRelation(DqCheck check, List<Map<String, Object>> rows) {
        String[] parts = DqRuleCatalog.relation(check.getEnumValues());
        if (parts == null) {
            return Result.fail(0, "字段关系没有配全");
        }
        int checked = 0;
        int bad = 0;
        for (Map<String, Object> row : rows) {
            Object left = row.get(check.getColumnName());
            Object right = row.get(parts[1]);
            if (isBlank(left) || isBlank(right)) {
                continue;
            }
            Integer cmp = compare(left, right);
            if (cmp == null) {
                continue;
            }
            checked++;
            if (!relationHolds(parts[0], cmp)) {
                bad++;
            }
        }
        if (checked == 0) {
            return Result.fail(0, "没有可比较的成对取值");
        }
        String detail = "关系不成立 " + bad + "/" + checked;
        return bad == 0 ? Result.pass(0, detail) : Result.fail(bad, detail);
    }

    private static Result conditionalPresent(DqCheck check, List<Map<String, Object>> rows) {
        String[] parts = DqRuleCatalog.conditional(check.getEnumValues());
        if (parts == null) {
            return Result.fail(0, "条件必填没有配全");
        }
        Set<String> when = splitEnum(parts[1]);
        int triggered = 0;
        int bad = 0;
        for (Map<String, Object> row : rows) {
            Object trigger = row.get(check.getColumnName());
            if (isBlank(trigger) || !when.contains(String.valueOf(trigger).trim())) {
                continue;
            }
            triggered++;
            if (isBlank(row.get(parts[0]))) {
                bad++;
            }
        }
        if (triggered == 0) {
            return Result.pass(0, "没有触发条件的行");
        }
        String detail = "条件满足但字段为空 " + bad + "/" + triggered;
        return bad == 0 ? Result.pass(0, detail) : Result.fail(bad, detail);
    }

    private static Result notFuture(DqCheck check, List<Map<String, Object>> rows, LocalDateTime now) {
        LocalDateTime clock = now == null ? LocalDateTime.now() : now;
        int tolerance = check.getMaxLagHours() == null ? 0 : check.getMaxLagHours();
        LocalDateTime limit = clock.plusHours(tolerance);
        int checked = 0;
        int bad = 0;
        for (Map<String, Object> row : rows) {
            LocalDateTime time = asTime(row.get(check.getColumnName()));
            if (time == null) {
                continue;
            }
            checked++;
            if (time.isAfter(limit)) {
                bad++;
            }
        }
        if (checked == 0) {
            return Result.fail(0, "字段「" + check.getColumnName() + "」没有可识别的时间");
        }
        String detail = "超前时间 " + bad + "/" + checked + "，允许不晚于 " + limit;
        return bad == 0 ? Result.pass(0, detail) : Result.fail(bad, detail);
    }

    private static Result numeric(DqCheck check, List<Map<String, Object>> rows) {
        int checked = 0;
        int bad = 0;
        for (Map<String, Object> row : rows) {
            Object value = row.get(check.getColumnName());
            if (isBlank(value)) {
                continue;
            }
            checked++;
            if (asNumber(value) == null) {
                bad++;
            }
        }
        if (checked == 0) {
            return Result.fail(0, "字段「" + check.getColumnName() + "」没有可核对的取值");
        }
        double rate = (double) bad / checked;
        double limit = check.getThreshold() != null ? check.getThreshold() : 0d;
        String detail = "非数字占比 " + percent(rate) + "，标准不超过 " + percent(limit);
        return rate <= limit + 1e-9 ? Result.pass(rate, detail) : Result.fail(rate, detail);
    }

    private static Result rowDuplicate(DqCheck check, List<Map<String, Object>> rows) {
        if (rows.isEmpty()) {
            return Result.fail(0, "没有采样行，无法计算整行重复");
        }
        Set<String> seen = new HashSet<>();
        for (Map<String, Object> row : rows) {
            seen.add(signature(row));
        }
        double rate = (double) (rows.size() - seen.size()) / rows.size();
        double limit = check.getThreshold() != null ? check.getThreshold() : 0d;
        String detail = "整行重复占比 " + percent(rate) + "，标准不超过 " + percent(limit);
        return rate <= limit + 1e-9 ? Result.pass(rate, detail) : Result.fail(rate, detail);
    }

    private static Result staleShare(DqCheck check, List<Map<String, Object>> rows, LocalDateTime now) {
        LocalDateTime clock = now == null ? LocalDateTime.now() : now;
        int limitHours = check.getMaxLagHours() != null ? check.getMaxLagHours() : 24;
        int checked = 0;
        int stale = 0;
        for (Map<String, Object> row : rows) {
            LocalDateTime time = asTime(row.get(check.getColumnName()));
            if (time == null) {
                continue;
            }
            checked++;
            if (Duration.between(time, clock).toHours() > limitHours) {
                stale++;
            }
        }
        if (checked == 0) {
            return Result.fail(0, "字段「" + check.getColumnName() + "」没有可识别的时间");
        }
        double rate = (double) stale / checked;
        double limit = check.getThreshold() != null ? check.getThreshold() : 0d;
        String detail = "过期占比 " + percent(rate) + "，标准不超过 " + percent(limit) + "，过期线 " + limitHours + " 小时";
        return rate <= limit + 1e-9 ? Result.pass(rate, detail) : Result.fail(rate, detail);
    }

    static boolean isBlank(Object v) {
        return v == null || String.valueOf(v).isBlank();
    }

    static Double asNumber(Object v) {
        if (v instanceof Number n) {
            return n.doubleValue();
        }
        if (v instanceof String s && !s.isBlank()) {
            try {
                return Double.parseDouble(s.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    static LocalDateTime asTime(Object v) {
        if (v instanceof LocalDateTime t) {
            return t;
        }
        if (v instanceof LocalDate d) {
            return d.atStartOfDay();
        }
        if (v instanceof java.sql.Timestamp ts) {
            return ts.toLocalDateTime();
        }
        if (v instanceof java.util.Date d) {
            return LocalDateTime.ofInstant(d.toInstant(), ZoneId.systemDefault());
        }
        if (v instanceof Number n) {
            long raw = n.longValue();
            long millis = raw > 10_000_000_000L ? raw : raw * 1000;
            return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault());
        }
        if (v instanceof String s && !s.isBlank()) {
            String text = s.trim().replace(' ', 'T');
            try {
                return LocalDateTime.parse(text);
            } catch (DateTimeParseException ignored) {
                try {
                    return LocalDate.parse(text.substring(0, Math.min(10, text.length()))).atStartOfDay();
                } catch (Exception ignoredAgain) {
                    return null;
                }
            }
        }
        return null;
    }

    private static Pattern compiledPattern(String spec) {
        String code = spec.toUpperCase(Locale.ROOT);
        return switch (code) {
            case "EMAIL" -> Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
            case "MOBILE" -> Pattern.compile("^1[3-9]\\d{9}$");
            case "INTEGER" -> Pattern.compile("^-?\\d+$");
            case "DATE", "ID_CN" -> null;
            default -> {
                try {
                    yield Pattern.compile(spec);
                } catch (PatternSyntaxException e) {
                    yield null;
                }
            }
        };
    }

    private static boolean matchesPattern(String spec, Pattern compiled, String text) {
        return switch (spec.toUpperCase(Locale.ROOT)) {
            case "DATE" -> asTime(text) != null;
            case "ID_CN" -> idCn(text);
            default -> compiled != null && compiled.matcher(text).matches();
        };
    }

    static boolean idCn(String raw) {
        String text = raw.trim().toUpperCase(Locale.ROOT);
        if (!text.matches("\\d{17}[\\dX]")) {
            return false;
        }
        int[] weights = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
        char[] check = "10X98765432".toCharArray();
        int sum = 0;
        for (int i = 0; i < 17; i++) {
            sum += (text.charAt(i) - '0') * weights[i];
        }
        return text.charAt(17) == check[sum % 11];
    }

    private static Integer compare(Object left, Object right) {
        Double leftNumber = asNumber(left);
        Double rightNumber = asNumber(right);
        if (leftNumber != null && rightNumber != null) {
            return Double.compare(leftNumber, rightNumber);
        }
        LocalDateTime leftTime = asTime(left);
        LocalDateTime rightTime = asTime(right);
        if (leftTime != null && rightTime != null && leftNumber == null && rightNumber == null) {
            return leftTime.compareTo(rightTime);
        }
        return String.valueOf(left).trim().compareTo(String.valueOf(right).trim());
    }

    private static boolean relationHolds(String op, int cmp) {
        return switch (op) {
            case "LTE" -> cmp <= 0;
            case "GTE" -> cmp >= 0;
            case "EQ" -> cmp == 0;
            case "NE" -> cmp != 0;
            default -> false;
        };
    }

    private static String signature(Map<String, Object> row) {
        return row.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .reduce((a, b) -> a + "|" + b)
                .orElse("");
    }

    private static Set<String> splitEnum(String raw) {
        Set<String> out = new HashSet<>();
        if (raw == null) {
            return out;
        }
        for (String part : raw.split("[,，、;；\\n]")) {
            String t = part.trim();
            if (!t.isEmpty()) {
                out.add(t);
            }
        }
        return out;
    }

    private static String percent(double rate) {
        return String.format(Locale.ROOT, "%.2f%%", rate * 100);
    }

    public record Result(boolean pass, double metric, String detail) {
        static Result pass(double metric, String detail) {
            return new Result(true, metric, detail);
        }

        static Result fail(double metric, String detail) {
            return new Result(false, metric, detail);
        }
    }
}
