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
import com.wisedata.core.analytics.dto.AskPlanAttempt;
import com.wisedata.core.analytics.dto.AskRunOptions;
import com.wisedata.core.analytics.dto.ExplorePlan;
import com.wisedata.core.analytics.dto.SlotFillResult;
import com.wisedata.core.config.AnalyticsProperties;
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
    private final AskCompileDiagnosticService askCompileDiagnosticService;
    private final AnalyticsProperties analyticsProperties;
    private final AnalyticsProvenanceAssembler provenanceAssembler;
    private final FlywheelEventRecorder flywheelEventRecorder;
    private final LegacyExplorePlannerChain legacyExplorePlannerChain;
    private final MetricFirstPlanner metricFirstPlanner;
    private final AskJoinPlanService askJoinPlanService;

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
            return clarifyWithDiagnostic(workQuestion, pack, AskPlanAttempt.Status.OK, null, null, false, false,
                    metricCandidates(pack));
        }
        String validationFeedback = null;
        String lastValidationError = null;
        AskPlanAttempt.Status lastPlanStatus = AskPlanAttempt.Status.JSON_EMPTY;
        String planDetail = null;
        Optional<AnalyticsQuery> planned = Optional.empty();
        for (int attempt = 0; attempt < 3; attempt++) {
            AskPlanAttempt planAttempt = askPlanService.plan(intent, pack, ctx.getPrevious(), validationFeedback);
            lastPlanStatus = planAttempt.status();
            planDetail = planAttempt.detail();
            if (planAttempt.query().isEmpty()) {
                break;
            }
            AnalyticsQuery adjusted = metricFirstPlanner.apply(planAttempt.query().get(), pack, workQuestion);
            AskDslValidator.ValidationResult vr = askDslValidator.validate(adjusted);
            if (vr.isValid()) {
                planned = Optional.of(adjusted);
                break;
            }
            validationFeedback = vr.getErrorMessage();
            lastValidationError = validationFeedback;
            AskExploreTraceLog.pipeline("plan-retry", trim(validationFeedback));
        }
        if (planned.isEmpty() && pack.getTables() != null && pack.getTables().size() >= 2) {
            AskPlanAttempt joinAttempt = askJoinPlanService.planJoin(intent, pack, ctx.getPrevious(), validationFeedback);
            if (joinAttempt.query().isPresent()) {
                AnalyticsQuery joinQuery = joinAttempt.query().get();
                AskDslValidator.ValidationResult jv = askDslValidator.validate(joinQuery);
                if (jv.isValid()) {
                    planned = Optional.of(joinQuery);
                    AskExploreTraceLog.pipeline("join-plan", "validated");
                } else {
                    lastValidationError = jv.getErrorMessage();
                    lastPlanStatus = joinAttempt.status();
                    planDetail = jv.getErrorMessage();
                    AskExploreTraceLog.pipeline("join-plan", "invalid " + trim(jv.getErrorMessage()));
                }
            } else if (joinAttempt.status() != AskPlanAttempt.Status.SKIPPED_POLICY
                    && joinAttempt.status() != AskPlanAttempt.Status.SKIPPED_DISABLED) {
                lastPlanStatus = joinAttempt.status();
                planDetail = joinAttempt.detail();
            }
        }
        boolean legacyEnabled = analyticsProperties.isLegacyExplorePlanners();
        boolean legacyHit = false;
        if (planned.isEmpty() && legacyEnabled) {
            planned = tryLegacyExplorePlan(workQuestion, ctx.getPrevious());
            legacyHit = planned.isPresent();
        }
        if (planned.isEmpty()) {
            return clarifyWithDiagnostic(workQuestion, pack, lastPlanStatus, planDetail, lastValidationError,
                    legacyEnabled, legacyHit, metricCandidates(pack));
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
        result.setDataSourceKind(AnalyticsDataSourceKindResolver.fromQuery(query));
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
        execution.setCandidates(candidates == null ? List.of() : candidates);
        execution.setUserMessage(message);
        execution.setMessage(message);
        execution.setDegradeCode(AnalyticsDegradeCode.NONE);
        AskExploreTraceLog.pipeline("clarify", trim(message));
        flywheelEventRecorder.recordPlanStage(question, planStage, execution);
        return execution;
    }

    private AnalyticsExecution clarifyWithDiagnostic(String question, AskEvidencePack pack,
            AskPlanAttempt.Status lastPlanStatus, String planDetail, String lastValidationError,
            boolean legacyEnabled, boolean legacyHit, List<String> metricCandidates) {
        AskCompileDiagnosticService.Diagnostic diagnostic = askCompileDiagnosticService.diagnose(
                pack, lastPlanStatus, planDetail, lastValidationError, legacyEnabled, legacyHit);
        String userMessage = askCompileDiagnosticService.formatUserMessage(diagnostic);
        String primaryMsg = askCompileDiagnosticService.formatPrimaryMessage(diagnostic);
        String secondaryMsg = askCompileDiagnosticService.formatSecondaryBlock(diagnostic);
        AnalyticsExecution execution = new AnalyticsExecution();
        execution.setClarify(true);
        execution.setSuccess(false);
        execution.setCandidates(metricCandidates == null ? List.of() : metricCandidates);
        execution.setClarifyCategory(diagnostic.primaryCategory().name());
        if (diagnostic.secondaryCategory() != null) {
            execution.setClarifySecondaryCategory(diagnostic.secondaryCategory().name());
        }
        execution.setClarifyPrimaryMessage(primaryMsg);
        execution.setClarifySecondaryMessage(secondaryMsg.isBlank() ? null : secondaryMsg.trim());
        execution.setUserMessage(userMessage);
        execution.setMessage(userMessage);
        execution.setDegradeCode(AnalyticsDegradeCode.NONE);
        AskExploreTraceLog.pipeline("clarify", diagnostic.primaryCategory().name() + " " + trim(userMessage));
        flywheelEventRecorder.recordPlanStage(question, diagnostic.primaryCategory().flywheelStage(), execution);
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