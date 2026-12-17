package com.wisedata.etl.transform;

import com.wisedata.common.exception.BizException;
import com.wisedata.core.datasource.model.ColumnSchema;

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
 * 行转列、列转行、排序、矩阵转置等确定性变换（内存行集）。
 */
public final class EtlDatasetTransforms {

    private EtlDatasetTransforms() {
    }

    public record TransformResult(List<ColumnSchema> columns, List<Map<String, Object>> rows) {
    }

    public static TransformResult pivotRowsToColumns(
            List<ColumnSchema> columns,
            List<Map<String, Object>> rows,
            List<String> rowKeyColumns,
            String pivotColumn,
            String valueColumn,
            String aggFunc) {
        requireColumn(columns, pivotColumn);
        requireColumn(columns, valueColumn);
        for (String k : rowKeyColumns) {
            requireColumn(columns, k);
        }
        String func = aggFunc == null || aggFunc.isBlank() ? "SUM" : aggFunc.toUpperCase(Locale.ROOT);

        Set<String> pivotValues = new LinkedHashSet<>();
        rows.stream()
                .map(r -> String.valueOf(r.get(pivotColumn)))
                .sorted(Comparator.naturalOrder())
                .forEach(pivotValues::add);

        Map<String, List<Map<String, Object>>> grouped = rows.stream().collect(Collectors.groupingBy(
                r -> rowKeyColumns.stream().map(c -> String.valueOf(r.get(c))).collect(Collectors.joining("\u0001")),
                LinkedHashMap::new,
                Collectors.toList()));

        List<ColumnSchema> outCols = new ArrayList<>();
        rowKeyColumns.forEach(c -> outCols.add(columnOf(columns, c)));
        List<String> pivotCols = new ArrayList<>();
        for (String pv : pivotValues) {
            String safe = safeColumnName(pv);
            pivotCols.add(safe);
            outCols.add(ColumnSchema.builder().name(safe).type("STRING").nullable(true).build());
        }

        List<Map<String, Object>> outRows = new ArrayList<>();
        for (List<Map<String, Object>> group : grouped.values()) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (String k : rowKeyColumns) {
                out.put(k, group.getFirst().get(k));
            }
            for (String pv : pivotValues) {
                List<Map<String, Object>> slice = group.stream()
                        .filter(r -> String.valueOf(r.get(pivotColumn)).equals(pv))
                        .toList();
                out.put(safeColumnName(pv), aggregate(slice, valueColumn, func));
            }
            outRows.add(out);
        }
        return new TransformResult(outCols, outRows);
    }

    public static TransformResult unpivotColumnsToRows(
            List<ColumnSchema> columns,
            List<Map<String, Object>> rows,
            List<String> idColumns,
            List<String> valueColumns,
            String attributeColumn,
            String valueColumn) {
        String attrCol = blank(attributeColumn) ? "attribute" : attributeColumn.trim();
        String valCol = blank(valueColumn) ? "value" : valueColumn.trim();
        for (String c : idColumns) {
            requireColumn(columns, c);
        }
        for (String c : valueColumns) {
            requireColumn(columns, c);
        }

        List<ColumnSchema> outCols = new ArrayList<>();
        idColumns.forEach(c -> outCols.add(columnOf(columns, c)));
        outCols.add(ColumnSchema.builder().name(attrCol).type("STRING").nullable(true).build());
        outCols.add(ColumnSchema.builder().name(valCol).type("STRING").nullable(true).build());

        List<Map<String, Object>> outRows = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            for (String src : valueColumns) {
                Map<String, Object> out = new LinkedHashMap<>();
                for (String id : idColumns) {
                    out.put(id, row.get(id));
                }
                out.put(attrCol, src);
                out.put(valCol, row.get(src));
                outRows.add(out);
            }
        }
        return new TransformResult(outCols, outRows);
    }

    public static TransformResult sortRows(
            List<ColumnSchema> columns,
            List<Map<String, Object>> rows,
            List<SortKey> sortKeys) {
        if (sortKeys == null || sortKeys.isEmpty()) {
            throw new BizException("sort requires at least one column");
        }
        for (SortKey k : sortKeys) {
            requireColumn(columns, k.column());
        }
        Comparator<Map<String, Object>> cmp = null;
        Comparator<String> strCmp = Comparator.nullsLast(String::compareTo);
        for (SortKey key : sortKeys) {
            Comparator<Map<String, Object>> c = Comparator.comparing(
                    r -> String.valueOf(r.get(key.column())),
                    key.descending() ? strCmp.reversed() : strCmp);
            cmp = cmp == null ? c : cmp.thenComparing(c);
        }
        List<Map<String, Object>> sorted = rows.stream().sorted(cmp).map(LinkedHashMap::new).collect(Collectors.toList());
        return new TransformResult(new ArrayList<>(columns), sorted);
    }

    public static TransformResult matrixTranspose(
            List<ColumnSchema> columns,
            List<Map<String, Object>> rows,
            String headerColumn) {
        if (columns.isEmpty()) {
            return new TransformResult(List.of(), List.of());
        }
        List<String> colNames = columns.stream().map(ColumnSchema::getName).toList();
        List<String> dynamicHeaders = new ArrayList<>();
        if (blank(headerColumn)) {
            for (int i = 0; i < rows.size(); i++) {
                dynamicHeaders.add("row_" + (i + 1));
            }
        } else {
            requireColumn(columns, headerColumn);
            for (Map<String, Object> row : rows) {
                dynamicHeaders.add(String.valueOf(row.get(headerColumn)));
            }
        }

        List<ColumnSchema> outCols = new ArrayList<>();
        outCols.add(ColumnSchema.builder().name("_field").type("STRING").nullable(true).build());
        for (String h : dynamicHeaders) {
            outCols.add(ColumnSchema.builder().name(safeColumnName(h)).type("STRING").nullable(true).build());
        }

        List<Map<String, Object>> outRows = new ArrayList<>();
        for (String field : colNames) {
            if (!blank(headerColumn) && field.equals(headerColumn)) {
                continue;
            }
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("_field", field);
            for (int i = 0; i < rows.size(); i++) {
                out.put(safeColumnName(dynamicHeaders.get(i)), rows.get(i).get(field));
            }
            outRows.add(out);
        }
        return new TransformResult(outCols, outRows);
    }

    public record SortKey(String column, boolean descending) {
    }

    private static Object aggregate(List<Map<String, Object>> group, String valueColumn, String func) {
        return switch (func) {
            case "COUNT" -> group.size();
            case "SUM" -> group.stream().mapToDouble(r -> toDouble(r.get(valueColumn))).sum();
            case "AVG" -> group.stream().mapToDouble(r -> toDouble(r.get(valueColumn))).average().orElse(0);
            case "MAX" -> group.stream().mapToDouble(r -> toDouble(r.get(valueColumn))).max().orElse(0);
            case "MIN" -> group.stream().mapToDouble(r -> toDouble(r.get(valueColumn))).min().orElse(0);
            case "FIRST" -> group.isEmpty() ? null : group.getFirst().get(valueColumn);
            default -> group.stream().mapToDouble(r -> toDouble(r.get(valueColumn))).sum();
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

    static String safeColumnName(String raw) {
        String s = raw == null ? "col" : raw.trim();
        if (s.isEmpty()) {
            s = "col";
        }
        s = s.replaceAll("[^a-zA-Z0-9_\\u4e00-\\u9fff]", "_");
        if (Character.isDigit(s.charAt(0))) {
            s = "c_" + s;
        }
        return s;
    }

    private static ColumnSchema columnOf(List<ColumnSchema> columns, String name) {
        return columns.stream()
                .filter(c -> name.equals(c.getName()))
                .findFirst()
                .orElse(ColumnSchema.builder().name(name).type("STRING").nullable(true).build());
    }

    private static void requireColumn(List<ColumnSchema> columns, String name) {
        if (blank(name)) {
            throw new BizException("column name is required");
        }
        boolean found = columns.stream().anyMatch(c -> name.equals(c.getName()));
        if (!found) {
            throw new BizException("column not found: " + name);
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}