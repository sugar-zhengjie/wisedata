package com.wisedata.etl.transform;

import com.wisedata.core.datasource.model.ColumnSchema;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 常见 ETL 节点类型的内存行级确定性变换（与 {@link com.wisedata.etl.store.NodeTempDatasetStore} 工具语义对齐）。
 */
public final class EtlStructuredRowEngine {

    private EtlStructuredRowEngine() {
    }

    public record RowBatch(List<ColumnSchema> columns, List<Map<String, Object>> rows) {
    }

    public static RowBatch selectColumns(RowBatch in, List<String> columns, boolean dropMode) {
        if (dropMode) {
            Set<String> drop = new LinkedHashSet<>(columns);
            List<String> keep = in.columns().stream().map(ColumnSchema::getName).filter(c -> !drop.contains(c)).toList();
            return project(in, keep);
        }
        return project(in, columns);
    }

    private static RowBatch project(RowBatch in, List<String> columnNames) {
        List<ColumnSchema> outCols = new ArrayList<>();
        for (String c : columnNames) {
            outCols.add(findColumn(in.columns(), c));
        }
        List<Map<String, Object>> outRows = in.rows().stream().map(row -> {
            Map<String, Object> m = new LinkedHashMap<>();
            for (String c : columnNames) {
                m.put(c, row.get(c));
            }
            return m;
        }).toList();
        return new RowBatch(outCols, outRows);
    }

    public static RowBatch filterRows(RowBatch in, String match, List<Condition> conditions) {
        if (conditions == null || conditions.isEmpty()) {
            return in;
        }
        boolean any = "ANY".equalsIgnoreCase(match);
        List<Map<String, Object>> out = in.rows().stream()
                .filter(row -> {
                    if (any) {
                        return conditions.stream().anyMatch(c -> evalCondition(row, c));
                    }
                    return conditions.stream().allMatch(c -> evalCondition(row, c));
                })
                .toList();
        return new RowBatch(in.columns(), out);
    }

    public static RowBatch deduplicate(RowBatch in, List<String> keyColumns, boolean keepLast) {
        Map<String, Map<String, Object>> unique = new LinkedHashMap<>();
        for (Map<String, Object> row : in.rows()) {
            String composite = keyColumns.stream().map(c -> String.valueOf(row.get(c))).collect(Collectors.joining("|"));
            if (keepLast) {
                unique.put(composite, row);
            } else {
                unique.putIfAbsent(composite, row);
            }
        }
        return new RowBatch(in.columns(), new ArrayList<>(unique.values()));
    }

    public static RowBatch fillNull(RowBatch in, List<FillRule> rules) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : in.rows()) {
            Map<String, Object> copy = new LinkedHashMap<>(row);
            for (FillRule rule : rules) {
                Object v = copy.get(rule.column());
                if (v == null || (rule.fillBlank() && StringUtils.hasText(rule.column())
                        && !StringUtils.hasText(String.valueOf(v).trim()))) {
                    copy.put(rule.column(), rule.value());
                }
            }
            rows.add(copy);
        }
        return new RowBatch(in.columns(), rows);
    }

    public static RowBatch replaceValues(RowBatch in, List<ReplaceRule> rules) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : in.rows()) {
            Map<String, Object> copy = new LinkedHashMap<>(row);
            for (ReplaceRule rule : rules) {
                Object val = copy.get(rule.column());
                if (val == null) {
                    continue;
                }
                String s = String.valueOf(val);
                if (rule.matchBlank() && !StringUtils.hasText(s.trim())) {
                    copy.put(rule.column(), rule.to());
                } else if (s.equals(rule.from())) {
                    copy.put(rule.column(), rule.to());
                }
            }
            rows.add(copy);
        }
        return new RowBatch(in.columns(), rows);
    }

    public static RowBatch groupAggregate(RowBatch in, List<String> groupBy, List<AggSpec> aggregates) {
        Map<String, List<Map<String, Object>>> grouped = in.rows().stream().collect(Collectors.groupingBy(
                r -> groupBy.stream().map(c -> String.valueOf(r.get(c))).collect(Collectors.joining("\u0001")),
                LinkedHashMap::new,
                Collectors.toList()));
        List<Map<String, Object>> outRows = new ArrayList<>();
        List<ColumnSchema> outCols = new ArrayList<>();
        groupBy.forEach(c -> outCols.add(findColumn(in.columns(), c)));
        for (AggSpec agg : aggregates) {
            String name = StringUtils.hasText(agg.alias()) ? agg.alias()
                    : agg.column() + "_" + agg.fn().toLowerCase(Locale.ROOT);
            outCols.add(ColumnSchema.builder().name(name).type("NUMBER").nullable(true).build());
        }
        for (List<Map<String, Object>> group : grouped.values()) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (String gc : groupBy) {
                out.put(gc, group.getFirst().get(gc));
            }
            for (AggSpec agg : aggregates) {
                String name = StringUtils.hasText(agg.alias()) ? agg.alias()
                        : agg.column() + "_" + agg.fn().toLowerCase(Locale.ROOT);
                out.put(name, aggregate(group, agg.column(), agg.fn()));
            }
            outRows.add(out);
        }
        return new RowBatch(outCols, outRows);
    }

    public static RowBatch addComputedColumn(RowBatch in, String columnName, String expression) {
        List<ColumnSchema> columns = new ArrayList<>(in.columns());
        columns.add(ColumnSchema.builder().name(columnName).type("STRING").nullable(true).build());
        List<Map<String, Object>> rows = in.rows().stream().map(row -> {
            Map<String, Object> copy = new LinkedHashMap<>(row);
            copy.put(columnName, evalBraceExpression(expression, row));
            return copy;
        }).toList();
        return new RowBatch(columns, rows);
    }

    public static RowBatch mergeColumns(RowBatch in, String newColumn, List<String> sourceColumns, String separator) {
        String sep = separator == null ? "" : separator;
        List<ColumnSchema> columns = new ArrayList<>(in.columns());
        columns.add(ColumnSchema.builder().name(newColumn).type("STRING").nullable(true).build());
        List<Map<String, Object>> rows = in.rows().stream().map(row -> {
            Map<String, Object> copy = new LinkedHashMap<>(row);
            String merged = sourceColumns.stream().map(c -> String.valueOf(row.get(c))).collect(Collectors.joining(sep));
            copy.put(newColumn, merged);
            return copy;
        }).toList();
        return new RowBatch(columns, rows);
    }

    private static String evalBraceExpression(String expression, Map<String, Object> row) {
        String result = expression == null ? "" : expression;
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            result = result.replace("{" + entry.getKey() + "}", String.valueOf(entry.getValue()));
        }
        return result;
    }

    /**
     * 按第一路数据的列结构纵向合并多路行（缺失列补 null）。
     */
    public static RowBatch unionRows(List<RowBatch> batches) {
        if (batches == null || batches.isEmpty()) {
            throw new IllegalArgumentException("union requires at least one dataset");
        }
        List<ColumnSchema> schema = new ArrayList<>(batches.getFirst().columns());
        List<String> colNames = schema.stream().map(ColumnSchema::getName).toList();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (RowBatch batch : batches) {
            for (Map<String, Object> row : batch.rows()) {
                Map<String, Object> m = new LinkedHashMap<>();
                for (String c : colNames) {
                    m.put(c, row.get(c));
                }
                rows.add(m);
            }
        }
        return new RowBatch(schema, rows);
    }

    public static RowBatch join(RowBatch left, RowBatch right, String leftKey, String rightKey, String joinType) {
        boolean leftJoin = joinType == null || "LEFT".equalsIgnoreCase(joinType);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> l : left.rows()) {
            boolean matched = false;
            for (Map<String, Object> r : right.rows()) {
                if (String.valueOf(l.get(leftKey)).equals(String.valueOf(r.get(rightKey)))) {
                    matched = true;
                    Map<String, Object> joined = new LinkedHashMap<>(l);
                    r.forEach((k, v) -> joined.put("r_" + k, v));
                    rows.add(joined);
                }
            }
            if (!matched && leftJoin) {
                rows.add(new LinkedHashMap<>(l));
            }
        }
        List<ColumnSchema> schema = new ArrayList<>(left.columns());
        right.columns().forEach(c -> schema.add(ColumnSchema.builder()
                .name("r_" + c.getName()).type(c.getType()).nullable(true).build()));
        return new RowBatch(schema, rows);
    }

    public record Condition(String column, String operator, String value) {
    }

    public record FillRule(String column, String value, boolean fillBlank) {
    }

    public record ReplaceRule(String column, String from, String to, boolean matchBlank) {
    }

    public record AggSpec(String column, String fn, String alias) {
    }

    private static boolean evalCondition(Map<String, Object> row, Condition c) {
        Object actual = row.get(c.column());
        String op = c.operator() == null ? "=" : c.operator().trim();
        if ("is_null".equalsIgnoreCase(op)) {
            return actual == null || !StringUtils.hasText(String.valueOf(actual).trim());
        }
        if ("is_not_null".equalsIgnoreCase(op)) {
            return actual != null && StringUtils.hasText(String.valueOf(actual).trim());
        }
        String s = actual == null ? "" : String.valueOf(actual);
        String expected = c.value() == null ? "" : c.value();
        return switch (op) {
            case "=", "eq" -> s.equals(expected);
            case "!=", "ne" -> !s.equals(expected);
            case "contains" -> s.contains(expected);
            case ">" -> compareNumeric(s, expected) > 0;
            case ">=" -> compareNumeric(s, expected) >= 0;
            case "<" -> compareNumeric(s, expected) < 0;
            case "<=" -> compareNumeric(s, expected) <= 0;
            default -> s.equals(expected);
        };
    }

    private static int compareNumeric(String a, String b) {
        try {
            return Double.compare(Double.parseDouble(a), Double.parseDouble(b));
        } catch (NumberFormatException e) {
            return a.compareTo(b);
        }
    }

    private static Object aggregate(List<Map<String, Object>> group, String column, String func) {
        String f = func == null ? "COUNT" : func.toUpperCase(Locale.ROOT);
        if ("COUNT".equals(f) && ("*".equals(column) || !StringUtils.hasText(column))) {
            return group.size();
        }
        return switch (f) {
            case "COUNT" -> group.stream().filter(r -> r.get(column) != null).count();
            case "SUM" -> group.stream().mapToDouble(r -> toDouble(r.get(column))).sum();
            case "AVG" -> group.stream().mapToDouble(r -> toDouble(r.get(column))).average().orElse(0);
            case "MIN" -> group.stream().mapToDouble(r -> toDouble(r.get(column))).min().orElse(0);
            case "MAX" -> group.stream().mapToDouble(r -> toDouble(r.get(column))).max().orElse(0);
            default -> group.size();
        };
    }

    private static double toDouble(Object val) {
        if (val == null) {
            return 0;
        }
        try {
            return Double.parseDouble(String.valueOf(val));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static ColumnSchema findColumn(List<ColumnSchema> columns, String name) {
        return columns.stream()
                .filter(c -> name.equals(c.getName()))
                .findFirst()
                .orElse(ColumnSchema.builder().name(name).type("STRING").nullable(true).build());
    }
}