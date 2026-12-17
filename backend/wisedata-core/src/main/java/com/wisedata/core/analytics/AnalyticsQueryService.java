package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.ChartSpec;
import com.wisedata.core.config.HarnessProperties;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.datasource.model.QueryResult;
import com.wisedata.core.semantic.SemanticService;
import com.wisedata.core.volume.VolumeIngestService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AnalyticsQueryService {

    private final DatasetService datasetService;
    private final SemanticService semanticService;
    private final VolumeIngestService volumeIngestService;
    private final HarnessProperties harnessProperties;

    public QueryResult previewDataset(Long datasetId, int limit) {
        int capped = Math.min(limit, harnessProperties.getAnalyticsRowLimit());
        return datasetService.previewDataset(datasetId, capped);
    }

    public ChartSpec buildChartFromQuery(QueryResult result, String title) {
        return buildChartFromQuery(result, title, null);
    }

    /**
     * 生成可直接绘制的柱状/折线图。度量列不是数字时，按类别计数，避免只剩表格。
     */
    public ChartSpec buildChartFromQuery(QueryResult result, String title, String question) {
        List<Map<String, Object>> rows = coerceRows(result.getRows() != null ? result.getRows() : List.of());
        List<String> columns = result.getColumns() != null
                ? result.getColumns().stream().map(c -> c.getName()).filter(n -> n != null && !n.isBlank()).toList()
                : List.of();
        if (columns.isEmpty() && !rows.isEmpty()) {
            columns = new ArrayList<>(rows.getFirst().keySet());
        }
        BiReportIntent intent = BiReportIntent.parse(question);
        String hintedX = matchColumn(columns, intent.dimension());
        String x = hintedX != null ? hintedX : pickCategory(columns, question);
        String hintedY = matchColumn(columns, intent.measure());
        String measure = hintedY != null && columnLooksNumeric(rows, hintedY) ? hintedY : pickMeasure(columns, rows);
        int limit = "pie".equals(intent.chartType()) ? 8 : 12;
        List<Map<String, Object>> plotted;
        String y;
        String chartTitle = title != null ? title : "查询结果";
        if (measure != null) {
            y = measure;
            plotted = topBySum(rows, x, y, limit);
        } else {
            y = "数量";
            plotted = topByCount(rows, x, limit);
            if (!intent.specified()) {
                chartTitle = chartTitle + "（按" + x + "计数）";
            }
        }
        String chartType = intent.chartType() != null ? intent.chartType() : (looksLikeDate(x) ? "line" : "bar");
        return ChartSpec.builder()
                .chartType(chartType)
                .title(chartTitle)
                .xField(List.of(x))
                .yField(List.of(y))
                .data(plotted)
                .build();
    }

    public boolean hasNumericMeasure(QueryResult result) {
        List<Map<String, Object>> rows = coerceRows(result.getRows() != null ? result.getRows() : List.of());
        List<String> columns = result.getColumns() != null
                ? result.getColumns().stream().map(c -> c.getName()).toList()
                : List.of();
        return pickMeasure(columns, rows) != null;
    }

    private static List<Map<String, Object>> coerceRows(List<Map<String, Object>> rows) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> copy = new LinkedHashMap<>();
            row.forEach((k, v) -> copy.put(k, coerceNumber(v)));
            out.add(copy);
        }
        return out;
    }

    private static Object coerceNumber(Object v) {
        if (v instanceof String s && !s.isBlank()) {
            try {
                return Double.parseDouble(s.trim());
            } catch (NumberFormatException ignored) {
                return v;
            }
        }
        return v;
    }

    private static String matchColumn(List<String> columns, String hint) {
        if (hint == null || hint.isBlank()) {
            return null;
        }
        String h = hint.trim().toLowerCase(Locale.ROOT);
        for (String col : columns) {
            if (col != null && col.toLowerCase(Locale.ROOT).contains(h)) {
                return col;
            }
        }
        if (h.contains("用户") || h.contains("人")) {
            for (String want : List.of("user_name", "username", "real_name", "create_by", "user_id")) {
                for (String col : columns) {
                    if (col != null && col.equalsIgnoreCase(want)) {
                        return col;
                    }
                }
            }
        }
        if (h.contains("时间") || h.contains("日期")) {
            for (String col : columns) {
                if (col != null && looksLikeDate(col)) {
                    return col;
                }
            }
        }
        return null;
    }

    private static String pickCategory(List<String> columns, String question) {
        List<String> preferred = new ArrayList<>();
        if (question != null && (question.contains("用户") || question.contains("人"))) {
            preferred.addAll(List.of("user_name", "username", "real_name", "create_by", "user_id"));
        }
        preferred.addAll(List.of("name", "label", "user_name", "username", "folder_name", "create_by"));
        for (String want : preferred) {
            for (String col : columns) {
                if (col.equalsIgnoreCase(want)) {
                    return col;
                }
            }
        }
        for (String col : columns) {
            if (!isIdColumn(col)) {
                return col;
            }
        }
        return columns.isEmpty() ? "类别" : columns.getFirst();
    }

    private static String pickMeasure(List<String> columns, List<Map<String, Object>> rows) {
        List<String> preferred = List.of("folder_count", "count", "amount", "total", "qty", "quantity", "num", "sum");
        for (String want : preferred) {
            for (String col : columns) {
                if (col.equalsIgnoreCase(want) && columnLooksNumeric(rows, col)) {
                    return col;
                }
            }
        }
        for (String col : columns) {
            if (!isIdColumn(col) && columnLooksNumeric(rows, col)) {
                return col;
            }
        }
        return null;
    }

    private static boolean isIdColumn(String col) {
        String n = col.toLowerCase(Locale.ROOT);
        return n.equals("id") || n.endsWith("_id") || n.endsWith("_by") || n.contains("flag");
    }

    private static List<Map<String, Object>> topBySum(List<Map<String, Object>> rows, String x, String y, int limit) {
        Map<String, Double> sums = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String key = label(row.get(x));
            double n = row.get(y) instanceof Number num ? num.doubleValue() : 0;
            sums.merge(key, n, Double::sum);
        }
        return topEntries(sums, x, y, limit);
    }

    private static List<Map<String, Object>> topByCount(List<Map<String, Object>> rows, String x, int limit) {
        Map<String, Double> counts = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            counts.merge(label(row.get(x)), 1d, Double::sum);
        }
        return topEntries(counts, x, "数量", limit);
    }

    private static List<Map<String, Object>> topEntries(Map<String, Double> values, String x, String y, int limit) {
        return values.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue(Comparator.reverseOrder()))
                .limit(limit)
                .map(e -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put(x, e.getKey());
                    row.put(y, e.getValue());
                    return row;
                })
                .toList();
    }

    private static String label(Object v) {
        if (v == null) {
            return "（空）";
        }
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? "（空）" : s;
    }

    private static boolean looksLikeDate(String field) {
        String n = field.toLowerCase(Locale.ROOT);
        return n.contains("date") || n.contains("time") || n.contains("_on");
    }

    private static boolean columnLooksNumeric(List<Map<String, Object>> rows, String col) {
        for (Map<String, Object> row : rows) {
            Object v = row.get(col);
            if (v instanceof Number) {
                return true;
            }
            if (v instanceof String s && !s.isBlank()) {
                try {
                    Double.parseDouble(s.trim());
                    return true;
                } catch (NumberFormatException ignored) {
                    return false;
                }
            }
        }
        return false;
    }

    public List<?> searchPublishedMetrics(String q) {
        return semanticService.listPublishedMetrics().stream()
                .filter(m -> q == null || q.isBlank()
                        || m.getName().contains(q) || m.getCode().contains(q))
                .toList();
    }

    public List<?> searchVolumeArtifacts(Long volumeId, String q) {
        return volumeIngestService.searchArtifacts(volumeId, q, 20);
    }
}