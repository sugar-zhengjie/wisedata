package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.ChartSpec;
import com.wisedata.core.entity.BiReport;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 根据问句、维度与结果形态推荐 chartType（看板多图与问数执行共用）。
 */
public final class ChartTypeRecommender {

    private ChartTypeRecommender() {
    }

    public static void applyToQuery(AnalyticsQuery query) {
        if (query == null) {
            return;
        }
        boolean multiMeasure = query.isExploreQuery()
                && query.getAdHocMeasures() != null
                && query.getAdHocMeasures().size() > 1;
        if (multiMeasure) {
            query.setChartType("table");
            return;
        }
        String current = query.getChartType();
        if (StringUtils.hasText(current) && ChartTypeCatalog.ALLOWED.contains(current.toLowerCase(Locale.ROOT))) {
            return;
        }
        query.setChartType(suggestPrimaryChartType(null, null, query, query.getQuestion()));
    }

    public static List<String> suggestDashboardChartTypes(BiReport report, ChartSpec chart, AnalyticsQuery query) {
        Set<String> types = new LinkedHashSet<>();
        types.add("table");

        int dimCount = query != null && query.getDimensions() != null ? query.getDimensions().size() : 0;
        if (dimCount == 0 && chart != null && chart.getXField() != null) {
            dimCount = chart.getXField().size();
        }
        int rowCount = chart != null && chart.getData() != null ? chart.getData().size() : 0;
        String blob = (questionBlob(report) + " " + columnBlob(chart)).toLowerCase(Locale.ROOT);

        if (blob.contains("人数") || blob.contains("count") || blob.contains("_cnt") || blob.contains("受试者")) {
            if (dimCount >= 2) {
                types.add("stacked_bar");
            } else if (rowCount > 0 && rowCount <= 12) {
                types.add("bar");
            } else {
                types.add("bar_horizontal");
            }
        }
        if (blob.contains("平均") || blob.contains("avg") || blob.contains("bmi") || blob.contains("age")) {
            types.add(dimCount >= 2 ? "line" : "bar");
        }
        if (blob.contains("占比") || blob.contains("比例") || blob.contains("饼")) {
            types.add("pie");
        }
        if (chart != null && StringUtils.hasText(chart.getChartType()) && !"table".equalsIgnoreCase(chart.getChartType())) {
            types.add(ChartTypeCatalog.normalize(chart.getChartType(), false));
        }
        if (query != null && StringUtils.hasText(query.getChartType())) {
            types.add(ChartTypeCatalog.normalize(query.getChartType(), false));
        }
        if (types.size() == 1) {
            types.add(rowCount > 0 && rowCount <= 10 ? "bar" : "bar_horizontal");
        }
        return new ArrayList<>(types);
    }

    static String suggestPrimaryChartType(BiReport report, ChartSpec chart, AnalyticsQuery query, String question) {
        List<String> types = suggestDashboardChartTypes(report, chart, query);
        for (String t : types) {
            if (!"table".equals(t)) {
                return t;
            }
        }
        return types.isEmpty() ? "bar" : types.getFirst();
    }

    private static String questionBlob(BiReport report) {
        if (report == null) {
            return "";
        }
        return (report.getQuestion() == null ? "" : report.getQuestion())
                + (report.getTitle() == null ? "" : report.getTitle());
    }

    private static String columnBlob(ChartSpec chart) {
        if (chart == null || chart.getData() == null || chart.getData().isEmpty()) {
            return "";
        }
        return String.join(" ", chart.getData().getFirst().keySet());
    }

    static String questionOnly(String question) {
        return question == null ? "" : question;
    }
}