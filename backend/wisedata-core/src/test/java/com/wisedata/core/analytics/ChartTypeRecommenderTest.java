package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.ChartSpec;
import com.wisedata.core.entity.BiReport;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChartTypeRecommenderTest {

    @Test
    void dashboardSuggestIncludesTableAndBarForCountQuestion() {
        BiReport report = new BiReport();
        report.setQuestion("各臂受试者人数");
        AnalyticsQuery query = new AnalyticsQuery();
        query.setDimensions(List.of("arm"));
        ChartSpec chart = ChartSpec.builder()
                .chartType("bar")
                .data(List.of(Map.of("arm", "A", "cnt", 10)))
                .build();

        List<String> types = ChartTypeRecommender.suggestDashboardChartTypes(report, chart, query);

        assertTrue(types.contains("table"));
        assertTrue(types.stream().anyMatch(t -> t.equals("bar") || t.equals("bar_horizontal") || t.equals("stacked_bar")));
    }

    @Test
    void catalogNormalizesUnknownChartType() {
        assertEquals("bar", ChartTypeCatalog.normalize("column", false));
        assertEquals("table", ChartTypeCatalog.normalize("pie", true));
    }
}