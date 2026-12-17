package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AnalyticsQuery;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class AnalyticsInsights {

    private AnalyticsInsights() {
    }

    public static Map<String, Object> analyze(AnalyticsQuery query, List<Map<String, Object>> rows,
                                              List<Map<String, Object>> merged) {
        String metric = query.getMetricCode();
        String labelColumn = query.getDimensions() == null || query.getDimensions().isEmpty()
                ? null
                : query.getDimensions().getFirst();
        List<Map<String, Object>> source = rows == null ? List.of() : rows;
        double total = 0d;
        String topLabel = null;
        double topValue = Double.NEGATIVE_INFINITY;
        for (Map<String, Object> row : source) {
            double value = AnalyticsCompare.number(row.get(metric));
            total += value;
            if (value > topValue) {
                topValue = value;
                topLabel = labelColumn == null ? query.getMetricName() : String.valueOf(row.get(labelColumn));
            }
        }
        if (topValue == Double.NEGATIVE_INFINITY) {
            topValue = 0d;
        }
        Map<String, Object> insight = new LinkedHashMap<>();
        insight.put("metric", query.getMetricName() != null ? query.getMetricName() : metric);
        insight.put("total", total);
        insight.put("topLabel", topLabel);
        insight.put("topValue", topValue);
        insight.put("share", total == 0d ? null : topValue / total);
        insight.put("method", method(query));

        if (merged != null && !merged.isEmpty()) {
            double current = 0d;
            double previous = 0d;
            for (Map<String, Object> row : merged) {
                current += AnalyticsCompare.number(row.get("本期"));
                previous += AnalyticsCompare.number(row.get("对比期"));
            }
            insight.put("current", current);
            insight.put("previous", previous);
            insight.put("delta", current - previous);
            insight.put("rate", previous == 0d ? null : (current - previous) / previous);
        }

        List<Map<String, Object>> anomalies = List.of();
        List<Map<String, Object>> forecast = List.of();
        if (isTimeSeries(query, source, labelColumn)) {
            anomalies = anomalies(source, labelColumn, metric);
            forecast = forecast(query, source, labelColumn, metric);
        }
        insight.put("anomalies", anomalies);
        insight.put("forecast", forecast);
        List<String> facts = facts(insight, query);
        insight.put("facts", facts);
        insight.put("narrative", String.join("", facts));
        return insight;
    }

    private static String method(AnalyticsQuery query) {
        List<String> parts = new ArrayList<>();
        if ("mom".equals(query.getComparison())) {
            parts.add("环比");
        } else if ("yoy".equals(query.getComparison())) {
            parts.add("同比");
        } else if ("contribution".equals(query.getComparison())) {
            parts.add("贡献度");
        }
        if (timeSeriesQuery(query)) {
            parts.add("z-score");
            parts.add("线性趋势");
        }
        return parts.isEmpty() ? "汇总" : String.join("、", parts);
    }

    private static boolean timeSeriesQuery(AnalyticsQuery query) {
        return query.getTimeColumn() != null && query.getTimeGrain() != null
                && query.getDimensions() != null && query.getDimensions().size() == 1
                && query.getTimeColumn().equals(query.getDimensions().getFirst());
    }

    private static boolean isTimeSeries(AnalyticsQuery query, List<Map<String, Object>> rows, String labelColumn) {
        return timeSeriesQuery(query) && labelColumn != null && rows.size() >= 3;
    }

    private static List<Map<String, Object>> anomalies(List<Map<String, Object>> rows, String label, String metric) {
        double sum = 0d;
        List<Double> values = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            double value = AnalyticsCompare.number(row.get(metric));
            values.add(value);
            sum += value;
        }
        double mean = sum / values.size();
        double square = 0d;
        for (double value : values) {
            square += (value - mean) * (value - mean);
        }
        double sd = Math.sqrt(square / values.size());
        List<Map<String, Object>> found = new ArrayList<>();
        if (sd < 1e-9) {
            return found;
        }
        for (int i = 0; i < rows.size(); i++) {
            double z = (values.get(i) - mean) / sd;
            if (Math.abs(z) > 3d) {
                Map<String, Object> point = new LinkedHashMap<>();
                point.put("label", String.valueOf(rows.get(i).get(label)));
                point.put("value", values.get(i));
                point.put("z", z);
                found.add(point);
            }
        }
        return found;
    }

    private static List<Map<String, Object>> forecast(AnalyticsQuery query, List<Map<String, Object>> rows,
                                                      String label, String metric) {
        int n = rows.size();
        double sumX = 0d;
        double sumY = 0d;
        double sumXY = 0d;
        double sumXX = 0d;
        for (int i = 0; i < n; i++) {
            double y = AnalyticsCompare.number(rows.get(i).get(metric));
            sumX += i;
            sumY += y;
            sumXY += i * y;
            sumXX += (double) i * i;
        }
        double denom = n * sumXX - sumX * sumX;
        if (Math.abs(denom) < 1e-9) {
            return List.of();
        }
        double slope = (n * sumXY - sumX * sumY) / denom;
        double intercept = (sumY - slope * sumX) / n;
        String lastLabel = String.valueOf(rows.get(n - 1).get(label));
        List<Map<String, Object>> points = new ArrayList<>();
        for (int step = 1; step <= 3; step++) {
            Map<String, Object> point = new LinkedHashMap<>();
            point.put("label", nextLabel(lastLabel, query.getTimeGrain(), step));
            point.put("value", intercept + slope * (n - 1 + step));
            point.put("estimated", true);
            points.add(point);
        }
        return points;
    }

    static String nextLabel(String lastLabel, String grain, int step) {
        try {
            if ("month".equals(grain) && lastLabel.length() >= 7) {
                return YearMonth.parse(lastLabel.substring(0, 7)).plusMonths(step).toString();
            }
            LocalDate date = LocalDate.parse(lastLabel.length() >= 10 ? lastLabel.substring(0, 10) : lastLabel);
            if ("week".equals(grain)) {
                return date.plusWeeks(step).toString();
            }
            if ("month".equals(grain)) {
                return date.plusMonths(step).toString();
            }
            return date.plusDays(step).toString();
        } catch (DateTimeParseException ex) {
            return "估计" + step;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<String> facts(Map<String, Object> insight, AnalyticsQuery query) {
        List<String> facts = new ArrayList<>();
        String metric = String.valueOf(insight.get("metric"));
        facts.add(metric + "合计 " + format(insight.get("total")) + "。");
        if (insight.get("topLabel") != null && query.getDimensions() != null && !query.getDimensions().isEmpty()) {
            String share = insight.get("share") == null ? "" : "，占 " + formatPercent(insight.get("share"));
            facts.add("最高是" + insight.get("topLabel") + "，数值 " + format(insight.get("topValue")) + share + "。");
        }
        if (insight.get("delta") != null) {
            String rate = insight.get("rate") == null ? "" : "，变化率 " + formatPercent(insight.get("rate"));
            String kind = "yoy".equals(query.getComparison()) ? "同比" : "环比";
            facts.add(kind + "差额 " + format(insight.get("delta")) + rate + "。");
        }
        List<Map<String, Object>> anomalies = (List<Map<String, Object>>) insight.get("anomalies");
        if (anomalies != null && !anomalies.isEmpty()) {
            StringBuilder text = new StringBuilder("异常点（z-score，绝对值大于 3）：");
            for (Map<String, Object> point : anomalies) {
                text.append(point.get("label")).append("（z=").append(format(point.get("z"))).append("）");
            }
            text.append("。");
            facts.add(text.toString());
        }
        List<Map<String, Object>> forecast = (List<Map<String, Object>>) insight.get("forecast");
        if (forecast != null && !forecast.isEmpty()) {
            StringBuilder text = new StringBuilder("预测方法：线性趋势。后续估计：");
            for (Map<String, Object> point : forecast) {
                text.append(point.get("label")).append(" ").append(format(point.get("value"))).append("；");
            }
            facts.add(text.toString());
        }
        facts.add("以上数字来自查询结果，方法为" + insight.get("method") + "。");
        return facts;
    }

    private static String format(Object value) {
        double number = AnalyticsCompare.number(value);
        if (Math.abs(number - Math.rint(number)) < 1e-6) {
            return String.valueOf((long) Math.rint(number));
        }
        return String.format(java.util.Locale.ROOT, "%.4f", number);
    }

    private static String formatPercent(Object value) {
        return String.format(java.util.Locale.ROOT, "%.2f%%", AnalyticsCompare.number(value) * 100d);
    }
}
