package com.wisedata.core.analytics;

import com.wisedata.common.exception.BizException;
import com.wisedata.core.analytics.dto.AnalyticsDegradeCode;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.ChartSpec;
import com.wisedata.core.analytics.dto.CompileOutcome;
import com.wisedata.core.analytics.dto.SlotFillResult;
import com.wisedata.core.config.HarnessProperties;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.datasource.model.QueryResult;
import com.wisedata.core.entity.DsDatasetColumn;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.semantic.SemanticService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AnalyticsExecutionService {

    private final SemanticService semanticService;
    private final SemanticQueryCompiler semanticQueryCompiler;
    private final ReadOnlySqlExecutor readOnlySqlExecutor;
    private final VerifiedQueryService verifiedQueryService;
    private final DatasetService datasetService;
    private final AnalyticsQualityGate qualityGate;
    private final HarnessProperties harnessProperties;

    public AnalyticsExecution ask(String question, AnalyticsQuery previous) {
        AnalyticsExecution planned = plan(question, previous);
        if (planned.isMarkVerified() || planned.isClarify() || planned.getQuery() == null) {
            return planned;
        }
        AnalyticsExecution executed = execute(planned.getQuery(), true);
        if (planned.getMessage() != null && executed.getMessage() == null) {
            executed.setMessage(planned.getMessage());
        }
        return executed;
    }

    public AnalyticsExecution plan(String question, AnalyticsQuery previous) {
        if (AnalyticsBoundaryGuard.looksCrossProject(question)) {
            AnalyticsExecution blocked = new AnalyticsExecution();
            blocked.setClarify(true);
            blocked.setDegradeCode(AnalyticsDegradeCode.CROSS_PROJECT);
            blocked.setMessage(AnalyticsBoundaryGuard.CROSS_PROJECT_MESSAGE);
            blocked.setUserMessage(AnalyticsBoundaryGuard.CROSS_PROJECT_MESSAGE);
            blocked.setSuccess(false);
            return blocked;
        }
        List<AnalyticsSlotFiller.MetricHint> metrics = new ArrayList<>();
        for (SemMetric metric : semanticService.listPublishedMetrics()) {
            metrics.add(new AnalyticsSlotFiller.MetricHint(metric.getId(), metric.getCode(), metric.getName()));
        }
        List<AnalyticsSlotFiller.VerifiedHint> verified = verifiedQueryService.hints();
        SlotFillResult first = AnalyticsSlotFiller.fill(question, previous, metrics, List.of(), verified, false);
        if (first.isMarkVerified() || first.isLocked() || (first.isClarify() && first.getQuery() == null)) {
            return fromFill(first);
        }
        if (first.getQuery() == null || first.getQuery().getMetricCode() == null) {
            return fromFill(first);
        }
        Long datasetId = first.getQuery().getDatasetId();
        if (datasetId == null) {
            datasetId = semanticQueryCompiler.datasetIdForMetric(first.getQuery().getMetricCode());
        }
        List<AnalyticsSlotFiller.ColumnHint> columns = new ArrayList<>();
        if (datasetId != null) {
            for (DsDatasetColumn column : datasetService.listColumns(datasetId)) {
                columns.add(new AnalyticsSlotFiller.ColumnHint(column.getColumnName(), column.getColumnAlias()));
            }
        }
        SlotFillResult filled = AnalyticsSlotFiller.fill(question, previous, metrics, columns, verified, true);
        if (filled.getQuery() != null && filled.getQuery().getDatasetId() == null) {
            filled.getQuery().setDatasetId(datasetId);
        }
        return fromFill(filled);
    }

    public AnalyticsExecution execute(AnalyticsQuery query, boolean applyRowPolicies) {
        CompileOutcome outcome = semanticQueryCompiler.compile(query, applyRowPolicies);
        AnalyticsExecution execution = new AnalyticsExecution();
        execution.setQuery(query);
        if (!outcome.isOk()) {
            execution.setSuccess(false);
            execution.setMessage(outcome.getMessage());
            execution.setDegradeCode(outcome.getDegradeCode() != null ? outcome.getDegradeCode() : AnalyticsDegradeCode.NONE);
            if (execution.getDegradeCode() == AnalyticsDegradeCode.CROSS_PROJECT) {
                execution.setUserMessage(AnalyticsBoundaryGuard.COMPILE_CROSS_PROJECT);
            } else {
                execution.setUserMessage(outcome.getMessage());
            }
            return execution;
        }
        int limit = query.getLimit() == null ? 200 : query.getLimit();
        int capped = Math.min(Math.max(limit, 1), harnessProperties.getAnalyticsRowLimit());
        try {
            QueryResult current = readOnlySqlExecutor.execute(outcome.getSql(), capped);
            QueryResult compare = null;
            if (outcome.getCompareSql() != null) {
                compare = readOnlySqlExecutor.execute(outcome.getCompareSql(), capped);
            }
            return buildSuccess(execution, query, outcome, current, compare, capped);
        } catch (BizException ex) {
            execution.setSuccess(false);
            execution.setMessage(ex.getMessage());
            if (ex.getMessage() != null && ex.getMessage().startsWith("QUERY_TIMEOUT")) {
                execution.setDegradeCode(AnalyticsDegradeCode.QUERY_TIMEOUT);
                execution.setUserMessage(rowLimitHint());
            } else {
                execution.setUserMessage(ex.getMessage());
            }
            return execution;
        }
    }

    private AnalyticsExecution buildSuccess(AnalyticsExecution execution, AnalyticsQuery query,
                                            CompileOutcome outcome, QueryResult current, QueryResult compare, int limit) {
        List<Map<String, Object>> currentRows = current.getRows() == null ? List.of() : current.getRows();
        List<Map<String, Object>> compareRows = compare == null || compare.getRows() == null ? List.of() : compare.getRows();
        List<Map<String, Object>> merged = null;
        String comparison = query.getComparison();
        if ("mom".equals(comparison) || "yoy".equals(comparison) || "contribution".equals(comparison)) {
            merged = AnalyticsCompare.merge(currentRows, compareRows, query.getDimensions(), query.getMetricCode());
        }
        ChartSpec chart = AnalyticsCharts.build(query, current, merged);
        Map<String, Object> insight = AnalyticsInsights.analyze(query, currentRows, merged);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> forecast = (List<Map<String, Object>>) insight.get("forecast");
        AnalyticsCharts.withForecast(chart, forecast);

        AnalyticsQualityGate.QualityAssessment quality = qualityGate.assess(query, currentRows.size());
        if (quality.risky()) {
            @SuppressWarnings("unchecked")
            List<String> facts = insight.get("facts") instanceof List<?> list
                    ? (List<String>) list
                    : new ArrayList<>();
            facts.add(0, quality.userMessage());
            insight.put("facts", facts);
            String narrative = String.valueOf(insight.getOrDefault("narrative", ""));
            insight.put("narrative", quality.userMessage() + narrative);
        }

        execution.setSuccess(true);
        execution.setSql(outcome.getSql());
        execution.setCompareSql(outcome.getCompareSql());
        execution.setRowCount(currentRows.size());
        execution.setChart(chart);
        execution.setInsight(insight);
        execution.setNarrative(String.valueOf(insight.getOrDefault("narrative", "")));
        execution.setQuery(outcome.getQuery());
        execution.setRowPoliciesApplied(outcome.isRowPoliciesApplied());
        execution.setDegradeCode(AnalyticsDegradeCode.NONE);

        if (outcome.isRowPoliciesApplied() && currentRows.isEmpty()) {
            execution.setDegradeCode(AnalyticsDegradeCode.POLICY_EMPTY);
            execution.setUserMessage("当前角色只能查看部分数据，本次结果为空。如需全量请申请更高权限或改用汇总层表。");
        } else if (currentRows.size() >= limit) {
            execution.setDegradeCode(AnalyticsDegradeCode.ROW_LIMIT);
            execution.setUserMessage(rowLimitHint());
        } else if (quality.risky()) {
            execution.setDegradeCode(AnalyticsDegradeCode.DATA_QUALITY);
            execution.setUserMessage(quality.userMessage());
        }
        return execution;
    }

    private static String rowLimitHint() {
        return "结果较多或查询较慢，建议缩短时间范围、减少维度，或改用已汇总的指标表。";
    }

    public Map<String, Object> translateMap(String question) {
        AnalyticsExecution planned = plan(question, null);
        java.util.Map<String, Object> map = new java.util.LinkedHashMap<>();
        if (planned.isClarify() || planned.getQuery() == null) {
            map.put("success", false);
            map.put("usedSemanticLayer", false);
            map.put("message", planned.getMessage() == null ? "未匹配已发布指标" : planned.getMessage());
            map.put("candidates", planned.getCandidates());
            return map;
        }
        CompileOutcome outcome = semanticQueryCompiler.compile(planned.getQuery(), true);
        map.put("success", outcome.isOk());
        map.put("usedSemanticLayer", outcome.isOk());
        map.put("message", outcome.isOk() ? "ok" : outcome.getMessage());
        map.put("metricCode", planned.getQuery().getMetricCode());
        map.put("metricName", planned.getQuery().getMetricName());
        map.put("datasetId", planned.getQuery().getDatasetId() == null ? 0 : planned.getQuery().getDatasetId());
        map.put("groupBy", planned.getQuery().getDimensions() == null ? "" : String.join(",", planned.getQuery().getDimensions()));
        if (outcome.isOk()) {
            map.put("sql", outcome.getSql());
        }
        map.put("query", planned.getQuery());
        return map;
    }

    private AnalyticsExecution fromFill(SlotFillResult filled) {
        AnalyticsExecution execution = new AnalyticsExecution();
        execution.setClarify(filled.isClarify());
        execution.setMarkVerified(filled.isMarkVerified());
        execution.setMessage(filled.getMessage());
        execution.setCandidates(filled.getCandidates());
        execution.setQuery(filled.getQuery());
        execution.setSuccess(false);
        if (filled.isClarify()) {
            execution.setUserMessage(filled.getMessage());
        }
        return execution;
    }
}