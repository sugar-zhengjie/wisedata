package com.wisedata.core.analytics;

import com.wisedata.common.enums.AnalyticsDegradeCode;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AnalyticsProvenance;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.AskCompileContext;
import com.wisedata.core.analytics.dto.AskEvidencePack;
import com.wisedata.core.analytics.dto.AskFeasibilityOutcome;
import com.wisedata.core.analytics.dto.AskIntent;
import com.wisedata.core.analytics.dto.AskIntentKind;
import com.wisedata.core.analytics.dto.AskRunOptions;
import com.wisedata.core.analytics.dto.ExplorePlan;
import com.wisedata.core.analytics.dto.SlotFillResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AskCompilePipeline {

    private final AskIntentService askIntentService;
    private final AskEvidencePackBuilder evidencePackBuilder;
    private final AskPlanService askPlanService;
    private final AskDslValidator askDslValidator;
    private final AskFeasibilityService askFeasibilityService;
    private final AnalyticsAskPreflightService preflightService;
    private final MetricAskClarifyService metricAskClarifyService;
    private final AnalyticsProvenanceAssembler provenanceAssembler;
    private final FlywheelEventRecorder flywheelEventRecorder;
    private final LegacyExplorePlannerChain legacyExplorePlannerChain;

    public AnalyticsExecution plan(AskCompileContext ctx) {
        AskExploreTraceLog.pipeline("start", "v2 questionLen="
                + (ctx.getQuestion() == null ? 0 : ctx.getQuestion().length()));
        AskIntent intent = askIntentService.recognize(ctx);
        if (intent.getKind() == AskIntentKind.NON_ANALYTICS) {
            return clarify(ctx.getQuestion(), FlywheelPlanStage.INTENT_NON_ANALYTICS,
                    "该问题不属于数据分析问数，请换个统计或汇总类问题。", List.of());
        }
        String workQuestion = StringUtils.hasText(intent.getNormalizedQuestion())
                ? intent.getNormalizedQuestion()
                : ctx.getQuestion();
        AskEvidencePack pack = evidencePackBuilder.build(workQuestion);
        if (!StringUtils.hasText(pack.getCatalogText()) || !pack.getCatalogText().contains("表 ")) {
            return clarify(workQuestion, FlywheelPlanStage.RAG_EMPTY,
                    "未找到数仓 Schema 索引，请先在数据集中重建表结构向量。",
                    List.of());
        }
        String validationFeedback = null;
        Optional<AnalyticsQuery> planned = Optional.empty();
        for (int attempt = 0; attempt < 3; attempt++) {
            planned = askPlanService.plan(intent, pack, ctx.getPrevious(), validationFeedback);
            if (planned.isEmpty()) {
                break;
            }
            AskDslValidator.ValidationResult vr = askDslValidator.validate(planned.get());
            if (vr.isValid()) {
                break;
            }
            validationFeedback = vr.getErrorMessage();
            AskExploreTraceLog.pipeline("plan-retry", trim(validationFeedback));
            planned = Optional.empty();
        }
        if (planned.isEmpty()) {
            planned = tryLegacyExplorePlan(workQuestion, ctx.getPrevious());
        }
        if (planned.isEmpty()) {
            String msg = "未能生成可执行的问数方案（DSL）。请补充表名、指标或过滤条件。";
            return clarify(workQuestion, FlywheelPlanStage.PLAN_EMPTY, msg, metricCandidates(pack));
        }
        AnalyticsQuery query = planned.get();
        AskRunOptions opts = ctx.optionsOrNone();
        if (opts.ephemeralAsk()) {
            query.setEphemeralAsk(true);
        }
        query.setQuestion(workQuestion);
        AskFeasibilityService.FeasibilityResult feas = askFeasibilityService.assess(
                intent, pack, query, workQuestion);
        if (feas.clarify()) {
            return clarify(workQuestion, FlywheelPlanStage.FEASIBILITY_CLARIFY, feas.message(), metricCandidates(pack));
        }
        SlotFillResult ready = SlotFillResult.ready(query);
        var dq = preflightService.check(query.getDatasetId());
        AnalyticsExecution result = fromReady(ready, dq, pack);
        result.setRequiresWarehouse(feas.requiresWarehouse() || intent.isRequiresWarehouseHint());
        result.setFeasibilityOutcome(feas.outcome().name());
        if (feas.outcome() == AskFeasibilityOutcome.NEEDS_WAREHOUSE) {
            result.setRequiresWarehouse(true);
        }
        String hint = opts.ephemeralAsk()
                ? "问数：轻量模式（不入仓），按检索 Schema 规划执行"
                : "问数：已根据 RAG 证据与规划器生成 DSL";
        result.setMessage(hint);
        result.setUserMessage(hint);
        AskExploreTraceLog.pipeline("done", "datasetId=" + query.getDatasetId()
                + " explore=" + query.isExploreQuery()
                + " requiresWarehouse=" + result.isRequiresWarehouse());
        result.setSuccess(true);
        flywheelEventRecorder.recordPlanStage(workQuestion, FlywheelPlanStage.PLAN_OK, result);
        return result;
    }

    private AnalyticsExecution fromReady(SlotFillResult ready,
                                         AnalyticsAskPreflightService.PreflightResult dq,
                                         AskEvidencePack pack) {
        AnalyticsExecution execution = new AnalyticsExecution();
        execution.setClarify(false);
        execution.setQuery(ready.getQuery());
        execution.setSuccess(false);
        AnalyticsProvenance p = provenanceAssembler.fromPlan(ready, dq);
        if (p == null) {
            p = new AnalyticsProvenance();
        }
        if (pack.getTermHits() != null) {
            p.setTermHits(new ArrayList<>(pack.getTermHits()));
        }
        if (pack.getColumnNames() != null) {
            p.setSchemaCandidatesUsed(new ArrayList<>(pack.getColumnNames()));
        }
        execution.setProvenance(p);
        return execution;
    }

    private AnalyticsExecution clarify(String question, String planStage, String message, List<String> candidates) {
        AnalyticsExecution execution = new AnalyticsExecution();
        execution.setClarify(true);
        execution.setSuccess(false);
        execution.setMessage(message);
        execution.setCandidates(candidates == null ? List.of() : candidates);
        List<String> cands = execution.getCandidates();
        String detail = metricAskClarifyService.formatUserMessage(question, cands);
        execution.setUserMessage(detail);
        execution.setMessage(detail);
        execution.setDegradeCode(AnalyticsDegradeCode.NONE);
        AskExploreTraceLog.pipeline("clarify", trim(message));
        flywheelEventRecorder.recordPlanStage(question, planStage, execution);
        return execution;
    }

    private static List<String> metricCandidates(AskEvidencePack pack) {
        if (pack.getMetricHints() == null) {
            return List.of();
        }
        return pack.getMetricHints().stream()
                .map(h -> h.name() + " (" + h.code() + ")")
                .collect(Collectors.toList());
    }

    private static String trim(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 200 ? s.substring(0, 199) + "…" : s;
    }

    /** Plan LLM 未产出时，走通用 ad_hoc + LLM 探索链（无业务特例）。 */
    private Optional<AnalyticsQuery> tryLegacyExplorePlan(String question, AnalyticsQuery previous) {
        Optional<ExplorePlan> legacy = legacyExplorePlannerChain.tryPlan(question, previous);
        if (legacy.isEmpty()) {
            AskExploreTraceLog.pipeline("legacy-fallback", "miss");
            return Optional.empty();
        }
        AnalyticsQuery q = legacy.get().query();
        AskDslValidator.ValidationResult vr = askDslValidator.validate(q);
        if (!vr.isValid()) {
            AskExploreTraceLog.pipeline("legacy-fallback", "invalid " + trim(vr.getErrorMessage()));
            return Optional.empty();
        }
        AskExploreTraceLog.pipeline("legacy-fallback", "ok datasetId=" + q.getDatasetId());
        return Optional.of(q);
    }
}