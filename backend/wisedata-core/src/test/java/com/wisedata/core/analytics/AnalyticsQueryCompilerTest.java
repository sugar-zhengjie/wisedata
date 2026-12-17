package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AnalyticsFilter;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AnalyticsQueryCompilerTest {

    @Test
    void compilesGroupedSqlAndPreviousPeriod() {
        AnalyticsQuery query = new AnalyticsQuery();
        query.setMetricCode("sales_amount");
        query.setDimensions(List.of("order_date", "region"));
        query.setTimeColumn("order_date");
        query.setTimeGrain("month");
        query.setTimeStart("2026-03-01");
        query.setTimeEnd("2026-03-31");
        query.setComparison("mom");
        AnalyticsFilter filter = new AnalyticsFilter();
        filter.setColumn("region");
        filter.setOp("eq");
        filter.setValue("华东");
        query.setFilters(List.of(filter));

        AnalyticsSqlCompiler.CompiledSql sql = AnalyticsSqlCompiler.compile(
                "MYSQL", "`dwd_sales`", "SUM(`amount`)", "sales_amount", query);

        assertThat(sql.sql()).contains("DATE_FORMAT(`order_date`, '%Y-%m')");
        assertThat(sql.sql()).contains("SUM(`amount`) AS `sales_amount`");
        assertThat(sql.sql()).contains("`region` = '华东'");
        assertThat(sql.sql()).contains("GROUP BY");
        assertThat(sql.sql()).doesNotContain(";");
        assertThat(sql.compareSql()).contains("2026-01-29");
        assertThat(sql.compareSql()).contains("< '2026-03-01'");
    }

    @Test
    void mandatoryFilterConditionInSql() {
        AnalyticsQuery query = new AnalyticsQuery();
        query.setMetricCode("sales_amount");
        query.setTimeColumn("order_date");
        query.setTimeStart("2026-01-01");
        query.setTimeEnd("2026-01-31");
        AnalyticsFilter mandatory = new AnalyticsFilter();
        mandatory.setColumn("is_test");
        mandatory.setOp("eq");
        mandatory.setValue("0");
        query.setFilters(List.of(mandatory));
        String sql = AnalyticsSqlCompiler.select("MYSQL", "`t`", "SUM(`amount`)", "sales_amount", query);
        assertThat(sql).contains("`is_test` = 0");
    }

    @Test
    void rowPolicyPredicateIsAndedByCallerCopy() {
        AnalyticsQuery query = new AnalyticsQuery();
        query.setMetricCode("sales_amount");
        query.setTimeColumn("order_date");
        query.setTimeStart("2026-01-01");
        query.setTimeEnd("2026-01-31");
        AnalyticsFilter policy = new AnalyticsFilter();
        policy.setColumn("org_id");
        policy.setOp("eq");
        policy.setValue("7");
        query.setFilters(List.of(policy));
        String sql = AnalyticsSqlCompiler.select("MYSQL", "`t`", "SUM(`amount`)", "sales_amount", query);
        assertThat(sql).contains("`org_id` = 7");
        assertThat(sql).contains("`order_date` >= '2026-01-01'");
        assertThat(sql).contains("`order_date` < '2026-02-01'");
    }

    @Test
    void followUpChangesChartAndFilterOnly() {
        AnalyticsQuery previous = new AnalyticsQuery();
        previous.setMetricCode("sales_amount");
        previous.setMetricName("销售额");
        previous.setDimensions(new java.util.ArrayList<>(List.of("region")));
        previous.setChartType("bar");
        previous.setComparison("none");
        List<AnalyticsSlotFiller.MetricHint> metrics = List.of(
                new AnalyticsSlotFiller.MetricHint(1L, "sales_amount", "销售额"));
        List<AnalyticsSlotFiller.ColumnHint> columns = List.of(
                new AnalyticsSlotFiller.ColumnHint("region", "地区"),
                new AnalyticsSlotFiller.ColumnHint("order_date", "日期"));
        var filled = AnalyticsSlotFiller.fill("改成折线，只看华东", previous, metrics, columns, List.of(), true, LocalDate.of(2026, 3, 15));
        assertThat(filled.isClarify()).isFalse();
        assertThat(filled.getQuery().getChartType()).isEqualTo("line");
        assertThat(filled.getQuery().getMetricCode()).isEqualTo("sales_amount");
        assertThat(filled.getQuery().getFilters()).hasSize(1);
        assertThat(filled.getQuery().getFilters().getFirst().getValue()).isEqualTo("华东");
    }

    @Test
    void comparisonWithoutRangeAsksForTime() {
        List<AnalyticsSlotFiller.MetricHint> metrics = List.of(
                new AnalyticsSlotFiller.MetricHint(1L, "sales_amount", "销售额"));
        List<AnalyticsSlotFiller.ColumnHint> columns = List.of(
                new AnalyticsSlotFiller.ColumnHint("order_date", "日期"));
        var filled = AnalyticsSlotFiller.fill("销售额环比", null, metrics, columns, List.of(), true, LocalDate.of(2026, 3, 15));
        assertThat(filled.isClarify()).isTrue();
        assertThat(filled.getMessage()).contains("时间范围");
    }

    @Test
    void momDeltaAndAnomalyComeFromNumbers() {
        AnalyticsQuery query = new AnalyticsQuery();
        query.setMetricCode("sales_amount");
        query.setMetricName("销售额");
        query.setTimeColumn("order_date");
        query.setTimeGrain("day");
        query.setComparison("mom");
        query.setDimensions(List.of("order_date"));
        List<java.util.Map<String, Object>> rows = new java.util.ArrayList<>();
        for (int day = 1; day <= 20; day++) {
            rows.add(java.util.Map.of("order_date", String.format("2026-03-%02d", day), "sales_amount", 5));
        }
        rows.add(java.util.Map.of("order_date", "2026-03-21", "sales_amount", 500));
        List<java.util.Map<String, Object>> merged = List.of(
                java.util.Map.of("本期", 130, "对比期", 80, "差额", 50, "变化率", 0.625));
        var insight = AnalyticsInsights.analyze(query, rows, merged);
        assertThat(insight.get("total")).isEqualTo(600d);
        assertThat(insight.get("delta")).isEqualTo(50d);
        assertThat(insight.get("narrative").toString()).contains("z-score");
        assertThat(insight.get("narrative").toString()).contains("线性趋势");
        @SuppressWarnings("unchecked")
        List<java.util.Map<String, Object>> anomalies = (List<java.util.Map<String, Object>>) insight.get("anomalies");
        assertThat(anomalies).isNotEmpty();
        @SuppressWarnings("unchecked")
        List<java.util.Map<String, Object>> forecast = (List<java.util.Map<String, Object>>) insight.get("forecast");
        assertThat(forecast).hasSize(3);
        assertThat(forecast.getFirst().get("label")).isEqualTo("2026-03-22");
    }
}
