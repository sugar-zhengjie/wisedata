package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AdHocMeasure;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.ChartSpec;
import com.wisedata.core.datasource.model.QueryResult;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class AnalyticsCharts {

    private AnalyticsCharts() {
    }

    public static ChartSpec build(AnalyticsQuery query, QueryResult current, List<Map<String, Object>> merged) {
        String metric = query.getMetricCode();
        String title = query.getQuestion() != null && !query.getQuestion().isBlank()
                ? query.getQuestion()
                : (query.getMetricName() != null ? query.getMetricName() : "查询结果");
        List<String> dims = query.getDimensions() == null ? List.of() : query.getDimensions();
        String comparison = query.getComparison();
        boolean compared = merged != null && !merged.isEmpty()
                && ("mom".equals(comparison) || "yoy".equals(comparison) || "contribution".equals(comparison));
        ChartTypeRecommender.applyToQuery(query);
        String chartType = query.getChartType() == null ? "bar" : query.getChartType();
        chartType = ChartTypeCatalog.normalize(chartType,
                query.isExploreQuery() && query.getAdHocMeasures() != null && query.getAdHocMeasures().size() > 1);
        if (query.isExploreQuery() && query.getAdHocMeasures() != null && query.getAdHocMeasures().size() > 1) {
            chartType = "table";
        }

        if ("kpi".equals(chartType) || dims.isEmpty()) {
            double value = 0d;
            List<Map<String, Object>> rows = current.getRows() == null ? List.of() : current.getRows();
            if (!rows.isEmpty()) {
                value = AnalyticsCompare.number(rows.getFirst().get(metric));
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("指标", query.getMetricName() != null ? query.getMetricName() : metric);
            row.put("值", value);
            return ChartSpec.builder()
                    .chartType("kpi")
                    .title(title)
                    .xField(List.of("指标"))
                    .yField(List.of("值"))
                    .data(List.of(row))
                    .build();
        }

        if (compared && "contribution".equals(comparison)) {
            String dim = businessDim(query);
            List<Map<String, Object>> data = new ArrayList<>();
            for (Map<String, Object> row : merged) {
                if (dim != null && query.getTimeColumn() != null && dim.equals(query.getTimeColumn())) {
                    continue;
                }
                Map<String, Object> point = new LinkedHashMap<>();
                String x = dim == null ? "整体" : String.valueOf(row.get(dim));
                point.put(dim == null ? "维度" : dim, x);
                point.put("差额", AnalyticsCompare.number(row.get("差额")));
                data.add(point);
            }
            String x = dim == null ? "维度" : dim;
            return ChartSpec.builder()
                    .chartType("bar")
                    .title(title)
                    .xField(List.of(x))
                    .yField(List.of("差额"))
                    .sort("desc")
                    .data(data)
                    .build();
        }

        if (compared && "dual_axis".equals(chartType)) {
            String x = dims.getFirst();
            List<Map<String, Object>> data = new ArrayList<>();
            for (Map<String, Object> row : merged) {
                Map<String, Object> point = new LinkedHashMap<>();
                point.put(x, row.get(x));
                point.put("本期", AnalyticsCompare.number(row.get("本期")));
                point.put("对比期", AnalyticsCompare.number(row.get("对比期")));
                data.add(point);
            }
            return ChartSpec.builder()
                    .chartType("dual_axis")
                    .title(title)
                    .xField(List.of(x))
                    .yField(List.of("本期", "对比期"))
                    .data(limit(data, 50))
                    .build();
        }

        List<Map<String, Object>> data = current.getRows() == null ? List.of() : new ArrayList<>(current.getRows());
        if ("pie".equals(chartType)) {
            data = limit(data, 8);
        } else if (!"table".equals(chartType)) {
            data = limit(data, 50);
        }
        String x = dims.getFirst();
        List<String> yFields = new ArrayList<>();
        if (query.isExploreQuery() && query.getAdHocMeasures() != null && !query.getAdHocMeasures().isEmpty()) {
            for (AdHocMeasure m : query.getAdHocMeasures()) {
                yFields.add(m.getAlias());
            }
        } else {
            yFields.add(metric);
        }
        String series = null;
        if ("stacked_bar".equals(chartType) && dims.size() >= 2) {
            series = dims.get(1);
        } else if (query.getSeriesField() != null) {
            series = query.getSeriesField();
        }
        return ChartSpec.builder()
                .chartType(chartType)
                .title(title)
                .xField(List.of(x))
                .yField(yFields)
                .seriesField(series)
                .sort(query.getSort())
                .data(data)
                .build();
    }

    @SuppressWarnings("unchecked")
    public static ChartSpec withForecast(ChartSpec chart, List<Map<String, Object>> forecast) {
        if (chart == null || forecast == null || forecast.isEmpty() || !"line".equals(chart.getChartType())) {
            return chart;
        }
        String x = chart.getXField().getFirst();
        String y = chart.getYField().getFirst();
        List<Map<String, Object>> data = new ArrayList<>();
        for (Map<String, Object> row : chart.getData()) {
            Map<String, Object> copy = new LinkedHashMap<>(row);
            copy.put("序列", "实际");
            data.add(copy);
        }
        for (Map<String, Object> point : forecast) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put(x, point.get("label"));
            row.put(y, point.get("value"));
            row.put("序列", "估计");
            data.add(row);
        }
        chart.setSeriesField("序列");
        chart.setData(data);
        return chart;
    }

    private static String businessDim(AnalyticsQuery query) {
        if (query.getDimensions() == null) {
            return null;
        }
        for (String dim : query.getDimensions()) {
            if (!dim.equals(query.getTimeColumn())) {
                return dim;
            }
        }
        return query.getDimensions().isEmpty() ? null : query.getDimensions().getFirst();
    }

    private static List<Map<String, Object>> limit(List<Map<String, Object>> rows, int max) {
        if (rows.size() <= max) {
            return rows;
        }
        return new ArrayList<>(rows.subList(0, max));
    }
}
