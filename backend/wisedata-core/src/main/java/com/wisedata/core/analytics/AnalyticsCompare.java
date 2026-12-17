package com.wisedata.core.analytics;

import com.wisedata.common.exception.BizException;
import com.wisedata.core.analytics.dto.AnalyticsQuery;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class AnalyticsCompare {

    private AnalyticsCompare() {
    }

    public static AnalyticsQuery previousPeriod(AnalyticsQuery query) {
        if (query.getTimeStart() == null || query.getTimeEnd() == null) {
            throw new BizException("comparison requires a time range");
        }
        LocalDate start = LocalDate.parse(query.getTimeStart());
        LocalDate end = LocalDate.parse(query.getTimeEnd());
        if (end.isBefore(start)) {
            throw new BizException("time range is reversed");
        }
        AnalyticsQuery previous = query.copy();
        previous.setComparison("none");
        if ("yoy".equals(query.getComparison())) {
            previous.setTimeStart(start.minusYears(1).toString());
            previous.setTimeEnd(end.minusYears(1).toString());
            return previous;
        }
        long days = ChronoUnit.DAYS.between(start, end) + 1;
        LocalDate previousEnd = start.minusDays(1);
        LocalDate previousStart = previousEnd.minusDays(days - 1);
        previous.setTimeStart(previousStart.toString());
        previous.setTimeEnd(previousEnd.toString());
        return previous;
    }

    public static List<Map<String, Object>> merge(List<Map<String, Object>> current,
                                                   List<Map<String, Object>> previous,
                                                   List<String> dimensions,
                                                   String metric) {
        Map<String, Map<String, Object>> joined = new LinkedHashMap<>();
        List<String> dims = dimensions == null ? List.of() : dimensions;
        for (Map<String, Object> row : current == null ? List.<Map<String, Object>>of() : current) {
            Map<String, Object> out = baseRow(dims, row);
            out.put("本期", number(row.get(metric)));
            out.put("对比期", 0d);
            joined.put(key(dims, row), out);
        }
        for (Map<String, Object> row : previous == null ? List.<Map<String, Object>>of() : previous) {
            String rowKey = key(dims, row);
            Map<String, Object> out = joined.computeIfAbsent(rowKey, ignored -> {
                Map<String, Object> created = baseRow(dims, row);
                created.put("本期", 0d);
                return created;
            });
            out.put("对比期", number(row.get(metric)));
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : joined.values()) {
            double now = number(row.get("本期"));
            double before = number(row.get("对比期"));
            row.put("差额", now - before);
            row.put("变化率", before == 0d ? null : (now - before) / before);
            rows.add(row);
        }
        return rows;
    }

    private static Map<String, Object> baseRow(List<String> dimensions, Map<String, Object> source) {
        Map<String, Object> row = new LinkedHashMap<>();
        for (String dim : dimensions) {
            row.put(dim, source.get(dim));
        }
        return row;
    }

    private static String key(List<String> dimensions, Map<String, Object> row) {
        if (dimensions.isEmpty()) {
            return "";
        }
        StringBuilder key = new StringBuilder();
        for (String dim : dimensions) {
            key.append(dim).append('=').append(row.get(dim)).append('|');
        }
        return key.toString();
    }

    public static double number(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value instanceof String text && !text.isBlank()) {
            try {
                return Double.parseDouble(text.trim());
            } catch (NumberFormatException ignored) {
                return 0d;
            }
        }
        return 0d;
    }
}
