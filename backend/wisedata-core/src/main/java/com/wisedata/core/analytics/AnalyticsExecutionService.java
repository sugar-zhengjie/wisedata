package com.wisedata.core.analytics;

import com.wisedata.common.exception.BizException;
import com.wisedata.common.enums.AnalyticsDegradeCode;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AskCompileContext;
import com.wisedata.core.analytics.dto.AnalyticsPlanHints;
import com.wisedata.core.analytics.dto.AnalyticsProvenance;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.AskRunOptions;
import com.wisedata.core.analytics.dto.ExplorePlan;
import com.wisedata.core.analytics.dto.ChartSpec;
import com.wisedata.core.analytics.dto.CompileOutcome;
import com.wisedata.core.analytics.dto.SlotFillResult;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.config.HarnessProperties;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.datasource.model.QueryResult;
import com.wisedata.core.entity.DsDatasetColumn;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.semantic.SemanticService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
@Slf4j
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
    private final TermResolutionService termResolutionService;
    private final AnalyticsRetrievalService retrievalService;
    private final AnalyticsAskPreflightService preflightService;
    private final AnalyticsProvenanceAssembler provenanceAssembler;
    private final AnalyticsProperties analyticsProperties;
    private final FlywheelEventRecorder flywheelEventRecorder;
    private final LegacyExplorePlannerChain legacyExplorePlannerChain;
    private final AskCompilePipeline askCompilePipeline;
    private final AskSemanticCatalogMaintainer askSemanticCatalogMaintainer;
    private final AskCatalogMaintainerV2 askCatalogMaintainerV2;
    private final MetricAskClarifyService metricAskClarifyService;

    public AnalyticsExecution ask(String question, AnalyticsQuery previous) {
        return ask(question, previous, AskRunOptions.none());
    }

    public AnalyticsExecution ask(String question, AnalyticsQuery previous, AskRunOptions options) {
        AskRunOptions opts = options == null ? AskRunOptions.none() : options;
        long start = System.nanoTime();
        int questionLen = question == null ? 0 : question.length();
        log.info("analytics ask start questionLen={} hasPrevious={} ephemeral={}",
                questionLen, previous != null, opts.ephemeralAsk());
        AnalyticsExecution planned = plan(question, previous, opts);
        if (planned.isMarkVerified() || planned.isClarify() || planned.getQuery() == null) {
            logAskDone(start, planned, false);
            flywheelEventRecorder.recordAsk(question, planned, (System.nanoTime() - start) / 1_000_000L, false);
            return planned;
        }
        if (isDqBlocked(planned)) {
            logAskDone(start, planned, false);
            flywheelEventRecorder.recordAsk(question, planned, (System.nanoTime() - start) / 1_000_000L, false);
            return planned;
        }
        AnalyticsExecution executed = executeAfterPlan(question, planned, previous, opts);
        logAskDone(start, executed, true);
        flywheelEventRecorder.recordAsk(question, executed, (System.nanoTime() - start) / 1_000_000L, true);
        return executed;
    }

    /**
     * Execute + semantic catalog + flywheel {@code recordAsk} for Graph execute node (plan already done).
     */
    public AnalyticsExecution executeAfterPlan(String question, AnalyticsExecution planned,
                                               AnalyticsQuery previous, AskRunOptions options) {
        AskRunOptions opts = options == null ? AskRunOptions.none() : options;
        if (planned == null || planned.getQuery() == null) {
            return planned;
        }
        if (planned.isMarkVerified() || planned.isClarify() || isDqBlocked(planned)) {
            return planned;
        }
        AnalyticsExecution executed = execute(planned.getQuery(), true);
        if (planned.getProvenance() != null && executed.getProvenance() == null) {
            executed.setProvenance(planned.getProvenance());
        }
        if (planned.getMessage() != null && executed.getMessage() == null) {
            executed.setMessage(planned.getMessage());
        }
        if (planned.getUserMessage() != null && executed.getUserMessage() == null) {
            executed.setUserMessage(planned.getUserMessage());
        }
        if (executed.isSuccess()) {
            ensureSemanticCatalogFromAsk(question, previous, executed, opts);
        }
        return executed;
    }

    public AnalyticsExecution plan(String question, AnalyticsQuery previous) {
        return plan(question, previous, AskRunOptions.none());
    }

    public AnalyticsExecution plan(String question, AnalyticsQuery previous, AskRunOptions options) {
        AskRunOptions opts = options == null ? AskRunOptions.none() : options;
        AnalyticsExecution cached = AnalyticsPlanRequestCache.getIfPresent(question);
        if (cached != null) {
            AskExploreTraceLog.planPhase("cache-hit", "questionLen=" + (question == null ? 0 : question.length()));
            return cached;
        }
        if (AnalyticsBoundaryGuard.looksCrossProject(question)) {
            log.warn("analytics plan blocked cross-project questionLen={}", question == null ? 0 : question.length());
            AnalyticsExecution blocked = new AnalyticsExecution();
            blocked.setClarify(true);
            blocked.setDegradeCode(AnalyticsDegradeCode.CROSS_PROJECT);
            blocked.setMessage(AnalyticsBoundaryGuard.CROSS_PROJECT_MESSAGE);
            blocked.setUserMessage(AnalyticsBoundaryGuard.CROSS_PROJECT_MESSAGE);
            blocked.setSuccess(false);
            flywheelEventRecorder.recordPlan(question, blocked);
            return cachePlan(question, blocked);
        }
        AskExploreTraceLog.planPhase("start", "questionLen=" + (question == null ? 0 : question.length())
                + " ephemeral=" + opts.ephemeralAsk());
        if (analyticsProperties.isAskPipelineV2()) {
            AskCompileContext ctx = AskCompileContext.builder()
                    .question(question)
                    .previous(previous)
                    .options(opts)
                    .build();
            AnalyticsExecution v2 = askCompilePipeline.plan(ctx);
            stampEphemeral(v2, opts);
            logPlanResult(v2);
            flywheelEventRecorder.recordPlan(question, v2);
            return cachePlan(question, v2);
        }
        AskExploreTraceLog.parsedAsk(NaturalLanguageAskParser.parse(question));
        Optional<AnalyticsExecution> explored = planFromExplore(question, previous, opts);
        if (explored.isPresent()) {
            AnalyticsExecution result = explored.get();
            stampEphemeral(result, opts);
            logPlanResult(result);
            flywheelEventRecorder.recordPlan(question, result);
            return cachePlan(question, result);
        }
        AskExploreTraceLog.planPhase("explore-miss", "falling through to published-metric slotFiller");

        List<AnalyticsProvenance.TermHit> termHits = termResolutionService.resolve(question);
        List<AnalyticsSlotFiller.MetricHint> metrics = buildMetricHints(question);
        List<AnalyticsSlotFiller.VerifiedHint> verified = verifiedQueryService.hints();
        AnalyticsPlanHints hints = AnalyticsPlanHints.builder().termHits(termHits).build();

        SlotFillResult first = AnalyticsSlotFiller.fill(question, previous, metrics, List.of(), verified, false, null, hints);
        logSlotFill(first);
        AnalyticsExecution early = finishPlan(first, null);
        if (early != null) {
            enrichExploreClarify(question, early);
            stampEphemeral(early, opts);
            logPlanResult(early);
            flywheelEventRecorder.recordPlan(question, early);
            flywheelEventRecorder.recordPlanStage(question, FlywheelPlanStage.LEGACY_SLOT, early);
            return cachePlan(question, early);
        }
        if (first.getQuery() == null || first.getQuery().getMetricCode() == null) {
            AnalyticsExecution incomplete = fromFill(first, null);
            AskExploreTraceLog.planPhase("incomplete", "clarify=" + incomplete.isClarify()
                    + " exploreShape=" + NaturalLanguageAskParser.looksLikeExploreShape(question));
            enrichExploreClarify(question, incomplete);
            stampEphemeral(incomplete, opts);
            logPlanResult(incomplete);
            flywheelEventRecorder.recordPlan(question, incomplete);
            flywheelEventRecorder.recordPlanStage(question, FlywheelPlanStage.LEGACY_SLOT, incomplete);
            return cachePlan(question, incomplete);
        }
        Long datasetId = first.getQuery().getDatasetId();
        if (datasetId == null) {
            datasetId = semanticQueryCompiler.datasetIdForMetric(first.getQuery().getMetricCode());
        }
        List<AnalyticsSlotFiller.ColumnHint> columns = listColumns(datasetId);
        if (datasetId != null) {
            hints.setSchemaColumnCandidates(retrievalService.schemaCandidates(
                    question, datasetId, analyticsProperties.getRetrievalTopK()));
        }
        SlotFillResult filled = AnalyticsSlotFiller.fill(
                question, previous, metrics, columns, verified, true, null, hints);
        if (filled.getQuery() != null && filled.getQuery().getDatasetId() == null) {
            filled.getQuery().setDatasetId(datasetId);
        }
        AnalyticsAskPreflightService.PreflightResult dq = preflightService.check(
                filled.getQuery() != null ? filled.getQuery().getDatasetId() : datasetId);
        AnalyticsExecution result = fromFill(filled, dq);
        stampEphemeral(result, opts);
        attachDqMessages(result, dq);
        logPlanResult(result);
        flywheelEventRecorder.recordPlan(question, result);
        flywheelEventRecorder.recordPlanStage(question, FlywheelPlanStage.LEGACY_SLOT, result);
        return cachePlan(question, result);
    }

    private static AnalyticsExecution cachePlan(String question, AnalyticsExecution execution) {
        AnalyticsPlanRequestCache.put(question, execution);
        return execution;
    }

    public AnalyticsExecution execute(AnalyticsQuery query, boolean applyRowPolicies) {
        long start = System.nanoTime();
        log.info("analytics execute start datasetId={} metricCode={} applyRowPolicies={}",
                query.getDatasetId(), query.getMetricCode(), applyRowPolicies);
        AnalyticsAskPreflightService.PreflightResult dq = preflightService.check(query.getDatasetId());
        if ("BLOCK".equals(dq.status())) {
            log.warn("analytics execute blocked by dq datasetId={} durationMs={}",
                    query.getDatasetId(), (System.nanoTime() - start) / 1_000_000L);
            return dqBlockedExecution(dq, query);
        }
        CompileOutcome outcome = semanticQueryCompiler.compile(query, applyRowPolicies);
        AnalyticsExecution execution = new AnalyticsExecution();
        execution.setQuery(query);
        execution.setDataSourceKind(AnalyticsDataSourceKindResolver.fromQuery(query));
        provenanceAssembler.enrich(execution, outcome);
        if (!outcome.isOk()) {
            execution.setSuccess(false);
            execution.setMessage(outcome.getMessage());
            execution.setDegradeCode(outcome.getDegradeCode() != null ? outcome.getDegradeCode() : AnalyticsDegradeCode.NONE);
            if (execution.getDegradeCode() == AnalyticsDegradeCode.CROSS_PROJECT) {
                execution.setUserMessage(AnalyticsBoundaryGuard.COMPILE_CROSS_PROJECT);
            } else {
                execution.setUserMessage(outcome.getMessage());
            }
            log.warn("analytics execute compile failed datasetId={} metricCode={} degrade={} durationMs={} msg={}",
                    query.getDatasetId(), query.getMetricCode(), execution.getDegradeCode(),
                    (System.nanoTime() - start) / 1_000_000L, outcome.getMessage());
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
            AnalyticsExecution built = buildSuccess(execution, query, outcome, current, compare, capped);
            provenanceAssembler.enrich(built, outcome);
            attachDqMessages(built, dq);
            log.info("analytics execute done datasetId={} metricCode={} rowCount={} durationMs={}",
                    query.getDatasetId(), query.getMetricCode(), built.getRowCount(),
                    (System.nanoTime() - start) / 1_000_000L);
            return built;
        } catch (BizException ex) {
            log.warn("analytics execute failed datasetId={} metricCode={} durationMs={}: {}",
                    query.getDatasetId(), query.getMetricCode(), (System.nanoTime() - start) / 1_000_000L,
                    ex.getMessage());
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

    private List<AnalyticsSlotFiller.MetricHint> buildMetricHints(String question) {
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        List<AnalyticsSlotFiller.MetricHint> metrics = new ArrayList<>();
        for (SemMetric metric : semanticService.listPublishedMetrics()) {
            metrics.add(new AnalyticsSlotFiller.MetricHint(metric.getId(), metric.getCode(), metric.getName()));
            seen.add(metric.getCode());
        }
        for (AnalyticsSlotFiller.MetricHint hint : retrievalService.metricCandidates(
                question, analyticsProperties.getRetrievalTopK())) {
            if (seen.add(hint.code())) {
                metrics.add(hint);
            }
        }
        return metrics;
    }

    private List<AnalyticsSlotFiller.ColumnHint> listColumns(Long datasetId) {
        List<AnalyticsSlotFiller.ColumnHint> columns = new ArrayList<>();
        if (datasetId != null) {
            for (DsDatasetColumn column : datasetService.listColumns(datasetId)) {
                columns.add(new AnalyticsSlotFiller.ColumnHint(column.getColumnName(), column.getColumnAlias()));
            }
        }
        return columns;
    }

    /**
     * 探索问数优先：多维度/多度量类问题不依赖已发布指标，避免被 SlotFiller 提前 clarify 拦住。
     */
    private Optional<AnalyticsExecution> planFromExplore(String question, AnalyticsQuery previous,
                                                         AskRunOptions opts) {
        Optional<ExplorePlan> explore = resolveExplorePlan(question, previous);
        if (explore.isEmpty()) {
            return Optional.empty();
        }
        ExplorePlan plan = explore.get();
        AnalyticsQuery q = plan.query();
        if (opts.ephemeralAsk()) {
            q.setEphemeralAsk(true);
        }
        SlotFillResult ready = SlotFillResult.ready(q);
        AnalyticsAskPreflightService.PreflightResult dq = preflightService.check(q.getDatasetId());
        AnalyticsExecution result = fromFill(ready, dq);
        StringBuilder msg = new StringBuilder(
                opts.ephemeralAsk() ? "问数：轻量模式（不入仓），正在按 ODS/探索 SQL 聚合"
                        : "问数：已理解维度/指标/筛选并执行聚合");
        String hint;
        if (opts.ephemeralAsk()) {
            hint = AskSemanticCatalogMaintainer.formatEphemeralCatalogHint(plan.catalog());
        } else {
            AskSemanticCatalogMaintainer.MaintenanceReport catalogReport =
                    maintainSemanticCatalogSafely(plan.catalog());
            recordSemanticDraftIfNeeded(question, catalogReport);
            hint = AskSemanticCatalogMaintainer.formatUserHint(catalogReport);
        }
        if (!hint.isBlank()) {
            msg.append("；").append(hint);
        } else if (!opts.ephemeralAsk()) {
            msg.append("（按数仓字段）");
        }
        result.setMessage(msg.toString());
        result.setUserMessage(msg.toString());
        attachDqMessages(result, dq);
        return Optional.of(result);
    }

    private void enrichExploreClarify(String question, AnalyticsExecution execution) {
        if (execution == null || !execution.isClarify()) {
            return;
        }
        if (StringUtils.hasText(execution.getClarifyCategory())) {
            return;
        }
        List<String> candidates = execution.getCandidates() == null ? List.of() : execution.getCandidates();
        String detail = metricAskClarifyService.formatUserMessage(question, candidates);
        execution.setUserMessage(detail);
        execution.setMessage(detail);
    }

    private Optional<ExplorePlan> resolveExplorePlan(String question, AnalyticsQuery previous) {
        return legacyExplorePlannerChain.tryPlan(question, previous);
    }

    private static void logSlotFill(SlotFillResult filled) {
        if (filled == null) {
            return;
        }
        String outcome = filled.isClarify() ? "clarify"
                : filled.isMarkVerified() ? "verified"
                : filled.getQuery() != null ? "ready" : "empty";
        int cands = filled.getCandidates() == null ? 0 : filled.getCandidates().size();
        AskExploreTraceLog.slotFiller(outcome, filled.getMessage(), cands);
    }

    private static void stampEphemeral(AnalyticsExecution execution, AskRunOptions opts) {
        if (opts == null || !opts.ephemeralAsk() || execution == null || execution.getQuery() == null) {
            return;
        }
        execution.getQuery().setEphemeralAsk(true);
    }

    /** 语义草稿登记失败不阻断探索问数执行（如未挂数据域）；正式发布仍走 DWD+ 校验。 */
    private void recordSemanticDraftIfNeeded(String question, AskSemanticCatalogMaintainer.MaintenanceReport report) {
        if (report == null
                || (report.createdDimensions().isEmpty() && report.createdMetrics().isEmpty())) {
            return;
        }
        flywheelEventRecorder.recordSemanticDraft(question, Map.of(
                "createdDims", report.createdDimensions(),
                "createdMetrics", report.createdMetrics()));
    }

    private AskSemanticCatalogMaintainer.MaintenanceReport maintainSemanticCatalogSafely(
            ExplorePlan.CatalogSeed seed) {
        if (!analyticsProperties.isAutoMaintainSemanticFromAsk()) {
            return AskSemanticCatalogMaintainer.MaintenanceReport.empty();
        }
        try {
            return askSemanticCatalogMaintainer.maintain(seed);
        } catch (BizException e) {
            log.warn("ask semantic catalog maintain skipped: {}", e.getMessage());
            return AskSemanticCatalogMaintainer.MaintenanceReport.empty();
        }
    }

    private AnalyticsExecution finishPlan(SlotFillResult first, AnalyticsAskPreflightService.PreflightResult dq) {
        if (first.isMarkVerified() || first.isLocked() || (first.isClarify() && first.getQuery() == null)) {
            return fromFill(first, dq);
        }
        if (first.getQuery() == null || first.getQuery().getMetricCode() == null) {
            return fromFill(first, dq);
        }
        return null;
    }

    private static boolean isDqBlocked(AnalyticsExecution planned) {
        return planned.getProvenance() != null
                && "BLOCK".equals(planned.getProvenance().getDqStatus())
                && !planned.isSuccess();
    }

    private AnalyticsExecution dqBlockedExecution(AnalyticsAskPreflightService.PreflightResult dq, AnalyticsQuery query) {
        AnalyticsExecution execution = new AnalyticsExecution();
        execution.setQuery(query);
        execution.setSuccess(false);
        execution.setDegradeCode(AnalyticsDegradeCode.DATA_QUALITY);
        String msg = dq.messages().isEmpty() ? "数据质量检查未通过，问数已阻断" : String.join("；", dq.messages());
        execution.setMessage(msg);
        execution.setUserMessage(msg);
        AnalyticsProvenance p = new AnalyticsProvenance();
        p.setDqStatus(dq.status());
        p.setDqMessages(dq.messages());
        execution.setProvenance(p);
        return execution;
    }

    private void attachDqMessages(AnalyticsExecution execution, AnalyticsAskPreflightService.PreflightResult dq) {
        if (dq == null || "OK".equals(dq.status())) {
            return;
        }
        if (execution.getProvenance() == null) {
            execution.setProvenance(new AnalyticsProvenance());
        }
        execution.getProvenance().setDqStatus(dq.status());
        execution.getProvenance().setDqMessages(dq.messages());
        if ("BLOCK".equals(dq.status())) {
            execution.setSuccess(false);
            execution.setDegradeCode(AnalyticsDegradeCode.DATA_QUALITY);
            String msg = dq.messages().isEmpty() ? "数据质量检查未通过" : String.join("；", dq.messages());
            execution.setMessage(msg);
            execution.setUserMessage(msg);
        } else if ("WARN".equals(dq.status()) && execution.getUserMessage() == null) {
            execution.setUserMessage(String.join("；", dq.messages()));
            if (execution.getDegradeCode() == null || execution.getDegradeCode() == AnalyticsDegradeCode.NONE) {
                execution.setDegradeCode(AnalyticsDegradeCode.DATA_QUALITY);
            }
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
        execution.setDataSourceKind(AnalyticsDataSourceKindResolver.fromQuery(outcome.getQuery()));
        execution.setRowPoliciesApplied(outcome.isRowPoliciesApplied());
        execution.setMandatoryFilterApplied(outcome.isMandatoryFilterApplied());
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
        map.put("provenance", planned.getProvenance());
        return map;
    }

    private AnalyticsExecution fromFill(SlotFillResult filled, AnalyticsAskPreflightService.PreflightResult dq) {
        AnalyticsExecution execution = new AnalyticsExecution();
        execution.setClarify(filled.isClarify());
        execution.setMarkVerified(filled.isMarkVerified());
        execution.setMessage(filled.getMessage());
        execution.setCandidates(filled.getCandidates());
        execution.setQuery(filled.getQuery());
        execution.setSuccess(false);
        execution.setProvenance(provenanceAssembler.fromPlan(filled, dq));
        if (filled.isClarify()) {
            execution.setUserMessage(filled.getMessage());
        }
        if (dq != null && "BLOCK".equals(dq.status())) {
            attachDqMessages(execution, dq);
        }
        return execution;
    }

    private void ensureSemanticCatalogFromAsk(String question, AnalyticsQuery previous, AnalyticsExecution executed,
                                              AskRunOptions opts) {
        AnalyticsQuery q = executed.getQuery();
        if (analyticsProperties.isAskPipelineV2()) {
            if (executed.isSuccess() && q != null) {
                AskSemanticCatalogMaintainer.MaintenanceReport report =
                        askCatalogMaintainerV2.maintainFromQuery(question, q);
                recordSemanticDraftIfNeeded(question, report);
                appendSemanticHint(executed, AskSemanticCatalogMaintainer.formatUserHint(report));
            }
            return;
        }
        if (q == null || !q.isExploreQuery()) {
            return;
        }
        if (q.isEphemeralAsk() || opts.ephemeralAsk()) {
            Optional<ExplorePlan> explore = resolveExplorePlan(question, previous);
            if (explore.isEmpty()) {
                return;
            }
            String hint = AskSemanticCatalogMaintainer.formatEphemeralCatalogHint(explore.get().catalog());
            if (hint.isBlank()) {
                return;
            }
            String base = executed.getUserMessage() != null ? executed.getUserMessage() : executed.getMessage();
            if (base != null && base.contains("本会话口径")) {
                return;
            }
            String merged = (base == null || base.isBlank() ? "" : base + "\n\n") + hint;
            executed.setUserMessage(merged);
            executed.setMessage(merged);
            return;
        }
        Optional<ExplorePlan> explore = resolveExplorePlan(question, previous);
        if (explore.isEmpty()) {
            return;
        }
        AskSemanticCatalogMaintainer.MaintenanceReport report =
                askSemanticCatalogMaintainer.maintain(explore.get().catalog());
        String hint = AskSemanticCatalogMaintainer.formatUserHint(report);
        if (hint.isBlank()) {
            return;
        }
        String base = executed.getUserMessage() != null ? executed.getUserMessage() : executed.getMessage();
        if (base != null && base.contains("语义层")) {
            return;
        }
        appendSemanticHint(executed, hint);
    }

    private static void appendSemanticHint(AnalyticsExecution executed, String hint) {
        if (hint == null || hint.isBlank()) {
            return;
        }
        String base = executed.getUserMessage() != null ? executed.getUserMessage() : executed.getMessage();
        if (base != null && base.contains("语义层")) {
            return;
        }
        String merged = (base == null || base.isBlank() ? "" : base + "\n\n") + hint;
        executed.setUserMessage(merged);
        executed.setMessage(merged);
    }

    private void logPlanResult(AnalyticsExecution result) {
        AnalyticsQuery q = result.getQuery();
        log.info("analytics plan done clarify={} markVerified={} explore={} metricCode={} datasetId={}",
                result.isClarify(), result.isMarkVerified(),
                q != null && q.isExploreQuery(),
                q == null ? null : q.getMetricCode(),
                q == null ? null : q.getDatasetId());
    }

    private static void logAskDone(long startNanos, AnalyticsExecution result, boolean executedSql) {
        long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
        AnalyticsQuery q = result.getQuery();
        log.info("analytics ask done durationMs={} executedSql={} success={} clarify={} rowCount={} metricCode={}",
                durationMs, executedSql, result.isSuccess(), result.isClarify(), result.getRowCount(),
                q == null ? null : q.getMetricCode());
    }
}