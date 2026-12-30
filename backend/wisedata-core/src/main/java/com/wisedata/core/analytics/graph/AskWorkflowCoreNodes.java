package com.wisedata.core.analytics.graph;

import com.wisedata.core.analytics.AnalyticsBoundaryGuard;
import com.wisedata.core.analytics.AnalyticsExecutionService;
import com.wisedata.core.analytics.AskExecuteRetrySupport;
import com.wisedata.core.analytics.AskPlanReflectionService;
import com.wisedata.core.analytics.FlywheelPlanStage;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AskIntentKind;
import com.wisedata.core.analytics.dto.AskRunOptions;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.analytics.FlywheelEventRecorder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class AskWorkflowCoreNodes {

    private final AnalyticsProperties analyticsProperties;
    private final AnalyticsExecutionService analyticsExecutionService;
    private final AskCompileGraphSteps compileSteps;
    private final FlywheelEventRecorder flywheelEventRecorder;
    private final AskPlanReflectionService askPlanReflectionService;

    public void resumeGate(AskWorkflowGraphState state) {
        long start = System.nanoTime();
        if (!state.isGraphResume()) {
            state.setRoute("boundary");
        } else {
            String from = state.getResumeFromNode() == null ? "plan" : state.getResumeFromNode();
            state.setRoute(switch (from) {
                case "intent" -> "jump_intent";
                case "evidence" -> "jump_evidence";
                default -> "jump_plan";
            });
        }
        state.pushNode("resume_gate", "checkpoint_resume", state.isGraphResume(), elapsedMs(start));
    }

    public void boundary(AskWorkflowGraphState state) {
        long start = System.nanoTime();
        String question = state.getQuestion();
        if (AnalyticsBoundaryGuard.looksCrossProject(question)) {
            AnalyticsExecution blocked = new AnalyticsExecution();
            blocked.setClarify(true);
            blocked.setMessage(AnalyticsBoundaryGuard.CROSS_PROJECT_MESSAGE);
            blocked.setUserMessage(AnalyticsBoundaryGuard.CROSS_PROJECT_MESSAGE);
            blocked.setSuccess(false);
            state.setExecution(blocked);
            state.setRoute("clarify");
            flywheelEventRecorder.recordPlan(question, blocked);
            state.pushNode("boundary", "cross_project_guard", true, elapsedMs(start));
            return;
        }
        state.setRoute(analyticsProperties.isAskPipelineV2() ? "v2" : "legacy_plan");
        state.pushNode("boundary", "pipeline_route", false, elapsedMs(start));
    }

    public void legacyPlan(AskWorkflowGraphState state) {
        long start = System.nanoTime();
        AskRunOptions opts = state.getOptions() == null ? AskRunOptions.none() : state.getOptions();
        AnalyticsExecution planned = analyticsExecutionService.plan(state.getQuestion(), state.getPrevious(), opts);
        state.setExecution(planned);
        routeAfterPlan(state, planned);
        state.pushNode("legacy_plan", "legacy_slot_or_explore", planned.isClarify(), elapsedMs(start));
    }

    public void intent(AskWorkflowGraphState state) {
        long start = System.nanoTime();
        state.setIntent(compileSteps.recognizeIntent(state.toCompileContext()));
        if (state.getIntent().getKind() == AskIntentKind.NON_ANALYTICS) {
            AnalyticsExecution ex = compileSteps.clarify(state.getQuestion(), FlywheelPlanStage.INTENT_NON_ANALYTICS,
                    "该问题不属于数据分析问数，请换个统计或汇总类问题。", List.of());
            state.setExecution(ex);
            state.setRoute("clarify");
        } else {
            state.setWorkQuestion(StringUtils.hasText(state.getIntent().getNormalizedQuestion())
                    ? state.getIntent().getNormalizedQuestion()
                    : state.getQuestion());
            state.setRoute("continue");
        }
        state.pushNode("intent", "intent_recognize", "clarify".equals(state.getRoute()), elapsedMs(start));
    }

    public void evidence(AskWorkflowGraphState state) {
        long start = System.nanoTime();
        state.setEvidencePack(compileSteps.buildEvidence(state.getWorkQuestion()));
        if (compileSteps.evidenceInsufficient(state.getEvidencePack())) {
            state.setRoute("clarify_diagnostic");
        } else {
            state.setRoute("continue");
        }
        state.pushNode("evidence", "evidence_pack", "clarify_diagnostic".equals(state.getRoute()), elapsedMs(start));
    }

    public void reflectPlan(AskWorkflowGraphState state) {
        long start = System.nanoTime();
        askPlanReflectionService.reflectBeforeReplan(state);
        state.pushNode("reflect", "plan_reflect", false, elapsedMs(start));
    }

    public void planValidate(AskWorkflowGraphState state) {
        long start = System.nanoTime();
        if (state.getEvidencePack() == null) {
            String wq = StringUtils.hasText(state.getWorkQuestion()) ? state.getWorkQuestion() : state.getQuestion();
            state.setWorkQuestion(wq);
            state.setEvidencePack(compileSteps.buildEvidence(wq));
        }
        compileSteps.runPlanValidateLoop(state);
        if (state.getPlannedQuery() != null) {
            state.setRoute("feasibility");
        } else {
            state.setRoute("join_plan");
        }
        state.pushNode("plan", "plan_validate_loop", false, elapsedMs(start));
    }

    public void joinPlan(AskWorkflowGraphState state) {
        long start = System.nanoTime();
        compileSteps.runJoinPlan(state);
        if (state.getPlannedQuery() != null) {
            state.setRoute("feasibility");
        } else {
            state.setRoute("legacy_fallback");
        }
        state.pushNode("join", "join_plan", false, elapsedMs(start));
    }

    public void legacyFallback(AskWorkflowGraphState state) {
        long start = System.nanoTime();
        compileSteps.runLegacyFallback(state);
        if (state.getPlannedQuery() != null) {
            state.setRoute("feasibility");
        } else {
            state.setRoute("clarify_diagnostic");
        }
        state.pushNode("legacy", "legacy_explore_fallback", false, elapsedMs(start));
    }

    public void clarifyDiagnostic(AskWorkflowGraphState state) {
        long start = System.nanoTime();
        AnalyticsExecution ex = compileSteps.clarifyWithDiagnostic(state);
        state.setExecution(ex);
        state.setRoute("clarify");
        state.pushNode("clarify", "plan_diagnostic", true, elapsedMs(start));
    }

    public void feasibility(AskWorkflowGraphState state) {
        long start = System.nanoTime();
        AnalyticsExecution result = compileSteps.finishFeasibility(state);
        state.setExecution(result);
        flywheelEventRecorder.recordPlan(state.getQuestion(), result);
        if (result.isClarify() || !result.isSuccess() || result.getQuery() == null) {
            state.setRoute("clarify");
        } else if (isDqBlocked(result)) {
            state.setRoute("clarify");
        } else {
            state.setRoute("execute");
        }
        state.pushNode("feasibility", "feasibility_preflight", !"execute".equals(state.getRoute()), elapsedMs(start));
    }

    public void executeSql(AskWorkflowGraphState state) {
        long start = System.nanoTime();
        AnalyticsExecution planned = state.getExecution();
        AnalyticsExecution executed = analyticsExecutionService.executeAfterPlan(
                state.getQuestion(), planned, state.getPrevious(), state.getOptions());
        state.setExecution(executed);
        long durationMs = state.getAskStartNano() > 0
                ? (System.nanoTime() - state.getAskStartNano()) / 1_000_000L
                : elapsedMs(start);
        boolean ranSql = executed != null && executed.isSuccess() && executed.getQuery() != null;
        if (planned != null && (planned.isClarify() || planned.getQuery() == null)) {
            flywheelEventRecorder.recordAsk(state.getQuestion(), executed, durationMs, false);
        } else if (executed != null) {
            flywheelEventRecorder.recordAsk(state.getQuestion(), executed, durationMs, ranSql);
        }
        if (executed == null || executed.isClarify() || !executed.isSuccess()) {
            if (AskExecuteRetrySupport.isRetriable(executed)
                    && state.getExecuteRetryCount() < analyticsProperties.getAskExecuteRetryMax()) {
                state.setExecuteRetryCount(state.getExecuteRetryCount() + 1);
                state.setLastExecuteError(executed != null && executed.getMessage() != null
                        ? executed.getMessage()
                        : "SQL 执行失败");
                state.setPlannedQuery(null);
                state.setRoute("replan_execute");
                flywheelEventRecorder.recordPlanStage(state.getQuestion(),
                        com.wisedata.core.analytics.FlywheelPlanStage.EXECUTE_REPLAN,
                        executed != null ? executed : new AnalyticsExecution());
            } else {
                state.setRoute("clarify");
            }
        } else {
            state.setRoute("continue");
        }
        state.pushNode("execute", "sql_execute", !"continue".equals(state.getRoute()), elapsedMs(start));
    }

    public void semanticCatalog(AskWorkflowGraphState state) {
        long start = System.nanoTime();
        // catalog maintenance already inside executeAfterPlan on success
        state.setRoute("continue");
        state.pushNode("catalog", "semantic_catalog", false, elapsedMs(start));
    }

    private static void routeAfterPlan(AskWorkflowGraphState state, AnalyticsExecution planned) {
        if (planned.isMarkVerified()) {
            state.setRoute("verified");
        } else if (planned.isClarify() || !planned.isSuccess() || planned.getQuery() == null) {
            state.setRoute("clarify");
        } else if (isDqBlocked(planned)) {
            state.setRoute("clarify");
        } else {
            state.setRoute("execute");
        }
    }

    private static boolean isDqBlocked(AnalyticsExecution planned) {
        return planned != null && planned.getProvenance() != null
                && "BLOCK".equals(planned.getProvenance().getDqStatus())
                && !planned.isSuccess();
    }

    private static long elapsedMs(long startNano) {
        return (System.nanoTime() - startNano) / 1_000_000L;
    }
}