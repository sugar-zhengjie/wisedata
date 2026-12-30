package com.wisedata.core.analytics.graph;

import com.wisedata.common.enums.AnalyticsDegradeCode;
import com.wisedata.core.analytics.*;
import com.wisedata.core.analytics.dto.*;
import com.wisedata.core.config.AnalyticsProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Shared ask-compile steps for {@link AskCompilePipeline} and Alibaba Graph nodes.
 */
@Component
@RequiredArgsConstructor
public class AskCompileGraphSteps {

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
    private final AskPlanReflectionService askPlanReflectionService;

    public AskIntent recognizeIntent(AskCompileContext ctx) {
        return askIntentService.recognize(ctx);
    }

    public AskEvidencePack buildEvidence(String workQuestion) {
        return evidencePackBuilder.build(workQuestion);
    }

    public boolean evidenceInsufficient(AskEvidencePack pack) {
        return !StringUtils.hasText(pack.getCatalogText()) || !pack.getCatalogText().contains("表 ");
    }

    public void runPlanValidateLoop(AskWorkflowGraphState state) {
        AskIntent intent = state.getIntent();
        AskEvidencePack pack = state.getEvidencePack();
        String workQuestion = state.getWorkQuestion();
        AnalyticsQuery previous = state.getPrevious();
        String validationFeedback = initialPlanFeedback(state);
        String lastValidationError = null;
        AskPlanAttempt.Status lastPlanStatus = AskPlanAttempt.Status.JSON_EMPTY;
        String planDetail = null;
        Optional<AnalyticsQuery> planned = Optional.empty();
        for (int attempt = 0; attempt < 3; attempt++) {
            AskPlanAttempt planAttempt = askPlanService.plan(intent, pack, previous, validationFeedback);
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
            lastValidationError = vr.getErrorMessage();
            state.setLastValidationError(lastValidationError);
            if (analyticsProperties.isAskPlanReflectionEnabled()) {
                validationFeedback = askPlanReflectionService.enrichValidationRetry(
                        state, lastValidationError, attempt);
            } else {
                validationFeedback = mergePlanFeedback(state.getLastExecuteError(), lastValidationError);
            }
            AskExploreTraceLog.pipeline("plan-retry", trim(lastValidationError));
        }
        state.setLastPlanStatus(lastPlanStatus);
        state.setPlanDetail(planDetail);
        state.setLastValidationError(lastValidationError);
        state.setValidationFeedback(validationFeedback);
        state.setPlannedQuery(planned.orElse(null));
        if (planned.isPresent()) {
            state.setLastExecuteError(null);
            if (state.getPlanReflectionNotes() != null) {
                state.getPlanReflectionNotes().clear();
            }
        }
    }

    private String initialPlanFeedback(AskWorkflowGraphState state) {
        if (analyticsProperties.isAskPlanReflectionEnabled()) {
            return askPlanReflectionService.buildFeedbackForPlan(state);
        }
        return mergePlanFeedback(state.getLastExecuteError(), state.getValidationFeedback());
    }

    private static String mergePlanFeedback(String executeError, String validationError) {
        StringBuilder sb = new StringBuilder();
        if (org.springframework.util.StringUtils.hasText(executeError)) {
            sb.append("上次 SQL 执行失败，请修正 DSL：\n").append(executeError);
        }
        if (org.springframework.util.StringUtils.hasText(validationError)) {
            if (!sb.isEmpty()) {
                sb.append("\n\n");
            }
            sb.append("上次 DSL 校验失败，请修正：\n").append(validationError);
        }
        return sb.isEmpty() ? null : sb.toString();
    }

    public void runJoinPlan(AskWorkflowGraphState state) {
        if (state.getPlannedQuery() != null) {
            return;
        }
        AskEvidencePack pack = state.getEvidencePack();
        if (pack.getTables() == null || pack.getTables().size() < 2) {
            return;
        }
        AskIntent intent = state.getIntent();
        AskPlanAttempt joinAttempt = askJoinPlanService.planJoin(
                intent, pack, state.getPrevious(), state.getValidationFeedback());
        if (joinAttempt.query().isPresent()) {
            AnalyticsQuery joinQuery = joinAttempt.query().get();
            AskDslValidator.ValidationResult jv = askDslValidator.validate(joinQuery);
            if (jv.isValid()) {
                state.setPlannedQuery(joinQuery);
                AskExploreTraceLog.pipeline("join-plan", "validated");
            } else {
                state.setLastValidationError(jv.getErrorMessage());
                state.setLastPlanStatus(joinAttempt.status());
                state.setPlanDetail(jv.getErrorMessage());
                AskExploreTraceLog.pipeline("join-plan", "invalid " + trim(jv.getErrorMessage()));
            }
        } else if (joinAttempt.status() != AskPlanAttempt.Status.SKIPPED_POLICY
                && joinAttempt.status() != AskPlanAttempt.Status.SKIPPED_DISABLED) {
            state.setLastPlanStatus(joinAttempt.status());
            state.setPlanDetail(joinAttempt.detail());
        }
    }

    public void runLegacyFallback(AskWorkflowGraphState state) {
        state.setLegacyEnabled(analyticsProperties.isLegacyExplorePlanners());
        if (state.getPlannedQuery() != null || !state.isLegacyEnabled()) {
            return;
        }
        Optional<AnalyticsQuery> legacy = tryLegacyExplorePlan(state.getWorkQuestion(), state.getPrevious());
        if (legacy.isPresent()) {
            state.setPlannedQuery(legacy.get());
            state.setLegacyHit(true);
        }
    }

    public AnalyticsExecution clarify(String question, String planStage, String message, List<String> candidates) {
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

    public AnalyticsExecution clarifyWithDiagnostic(AskWorkflowGraphState state) {
        String question = state.getWorkQuestion();
        AskEvidencePack pack = state.getEvidencePack();
        AskCompileDiagnosticService.Diagnostic diagnostic = askCompileDiagnosticService.diagnose(
                pack, state.getLastPlanStatus(), state.getPlanDetail(), state.getLastValidationError(),
                state.isLegacyEnabled(), state.isLegacyHit());
        String userMessage = askCompileDiagnosticService.formatUserMessage(diagnostic);
        String primaryMsg = askCompileDiagnosticService.formatPrimaryMessage(diagnostic);
        String secondaryMsg = askCompileDiagnosticService.formatSecondaryBlock(diagnostic);
        AnalyticsExecution execution = new AnalyticsExecution();
        execution.setClarify(true);
        execution.setSuccess(false);
        execution.setCandidates(metricCandidates(pack));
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

    public AnalyticsExecution finishFeasibility(AskWorkflowGraphState state) {
        AnalyticsQuery query = state.getPlannedQuery();
        AskIntent intent = state.getIntent();
        AskEvidencePack pack = state.getEvidencePack();
        String workQuestion = state.getWorkQuestion();
        AskRunOptions opts = state.getOptions() == null ? AskRunOptions.none() : state.getOptions();
        if (opts.ephemeralAsk()) {
            query.setEphemeralAsk(true);
        }
        query.setQuestion(workQuestion);
        AskFeasibilityService.FeasibilityResult feas = askFeasibilityService.assess(intent, pack, query, workQuestion);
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
        result.setSuccess(true);
        AskExploreTraceLog.pipeline("done", "datasetId=" + query.getDatasetId()
                + " explore=" + query.isExploreQuery()
                + " requiresWarehouse=" + result.isRequiresWarehouse());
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

    public static List<String> metricCandidates(AskEvidencePack pack) {
        if (pack == null || pack.getMetricHints() == null) {
            return List.of();
        }
        return pack.getMetricHints().stream()
                .map(h -> h.name() + " (" + h.code() + ")")
                .collect(Collectors.toList());
    }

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

    private static String trim(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 200 ? s.substring(0, 199) + "…" : s;
    }
}