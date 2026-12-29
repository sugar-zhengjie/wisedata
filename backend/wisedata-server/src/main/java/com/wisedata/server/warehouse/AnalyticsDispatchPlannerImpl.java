package com.wisedata.server.warehouse;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.enums.AgentType;
import com.wisedata.common.workflow.WorkflowTraceContext;
import com.wisedata.core.analytics.AskClarifyPayload;
import com.wisedata.core.analytics.AnalyticsExecutionService;
import com.wisedata.core.analytics.MetricAskClarifyService;
import com.wisedata.core.analytics.AskExploreTraceLog;
import com.wisedata.core.analytics.NaturalLanguageAskParser;
import com.wisedata.core.analytics.FlywheelEventRecorder;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.config.AskReadyProperties;
import com.wisedata.core.warehouse.AnalyticsReadinessService;
import com.wisedata.core.warehouse.HarnessWorkflowUserIntent;
import com.wisedata.core.warehouse.dto.AnalyticsReadinessDecision;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.harness.ask.AskWarehousePreferences;
import com.wisedata.harness.conversation.ConversationContextService;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.orchestration.AnalyticsDispatchPlanner;
import com.wisedata.harness.orchestration.RoutedIntent;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.workflow.WorkflowRunCoordinator;
import com.wisedata.harness.workflow.PlannerWorkflowSink;
import com.wisedata.harness.workflow.WorkflowTraceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class AnalyticsDispatchPlannerImpl implements AnalyticsDispatchPlanner {

    private static final String QUERY_SLOT = "analyticsQuery";

    private final AnalyticsReadinessService analyticsReadinessService;
    private final AnalyticsExecutionService analyticsExecutionService;
    private final WarehousePlanOrchestrator warehousePlanOrchestrator;
    private final ConversationContextService conversationContextService;
    private final HarnessSessionService harnessSessionService;
    private final AskReadyProperties askReadyProperties;
    private final PlannerWorkflowSink plannerWorkflowSink;
    private final WorkflowTraceService workflowTraceService;
    private final WorkflowRunCoordinator workflowRunCoordinator;
    private final FlywheelEventRecorder flywheelEventRecorder;
    private final MetricAskClarifyService metricAskClarifyService;
    private final ObjectMapper objectMapper;
    private final AnalyticsProperties analyticsProperties;

    @Override
    public boolean appliesTo(RoutedIntent routed) {
        return routed != null
                && !routed.isMixed()
                && routed.getAgentType() == AgentType.ANALYTICS
                && askReadyProperties.isPlannerEnabledForAnalytics();
    }

    @Override
    public Optional<AgentResponse> beforeAnalytics(AgentRequest request, RoutedIntent routed) {
        String sessionId = request.getSessionId();
        String userMessage = request.getUserMessage();
        AskExploreTraceLog.harnessWorkflow(sessionId, "beforeAnalytics", "enter",
                "msgLen=" + (userMessage == null ? 0 : userMessage.length())
                        + " exploreShape=" + NaturalLanguageAskParser.looksLikeExploreShape(userMessage));
        Map<String, Object> slots = harnessSessionService.getSlots(sessionId);

        if (shouldEnterLightAskNow(request, slots)) {
            return dispatchLightAsk(request);
        }

        Object skipFlag = slots.get("plannerSkipReadinessOnce");
        if (Boolean.TRUE.equals(skipFlag) || "true".equalsIgnoreCase(String.valueOf(skipFlag))) {
            harnessSessionService.mergeSlots(sessionId, Map.of("plannerSkipReadinessOnce", false));
            plannerWorkflowSink.updateStep(sessionId, "etl_run", "success", "ETL 已完成", Map.of());
            plannerWorkflowSink.updateStep(sessionId, "analytics_chart", "running", "续跑问数…", Map.of());
            return Optional.empty();
        }

        if (isConfirmExecuteAsk(request)) {
            String question = resolvePendingQuestion(slots, userMessage);
            if (tryCheckAndRunImmediately(request.toBuilder().userMessage(question).build())) {
                harnessSessionService.mergeSlots(sessionId, Map.of(
                        WorkflowRunCoordinator.SLOT_AWAITING_ASK_CONFIRM, false,
                        WorkflowRunCoordinator.SLOT_AWAITING_CLARIFY, false));
                plannerWorkflowSink.updateStep(sessionId, "analytics_chart", "running", "直接问数：正在查询…", Map.of());
                return Optional.empty();
            }
            Optional<AgentResponse> blocked = validateReadyToExecuteAsk(sessionId, question, true);
            if (blocked.isPresent()) {
                return blocked;
            }
            harnessSessionService.mergeSlots(sessionId, Map.of(
                    WorkflowRunCoordinator.SLOT_AWAITING_ASK_CONFIRM, false,
                    WorkflowRunCoordinator.SLOT_AWAITING_CLARIFY, false));
            plannerWorkflowSink.updateStep(sessionId, "analytics_chart", "running", "直接问数：正在查询…", Map.of());
            return Optional.empty();
        }

        if (isRecheckAskOnly(request)) {
            String question = resolvePendingQuestion(slots, userMessage);
            Optional<AgentResponse> blocked = validateReadyToExecuteAsk(sessionId, question, false);
            if (blocked.isPresent()) {
                return blocked;
            }
            harnessSessionService.mergeSlots(sessionId, Map.of(
                    WorkflowRunCoordinator.SLOT_AWAITING_ASK_CONFIRM, true,
                    "plannerPendingQuestion", question));
            plannerWorkflowSink.updateStep(sessionId, "readiness", "success", "问数条件检查通过", Map.of());
            plannerWorkflowSink.updateStep(sessionId, "analytics_chart", "waiting_user",
                    "可执行问数", Map.of("readyToExecute", true, "canRetryConfirm", true));
            return Optional.of(buildRecheckOkResponse(question));
        }

        if (Boolean.TRUE.equals(slots.get(WorkflowRunCoordinator.SLOT_AWAITING_BUILD_CONFIRM))
                && HarnessWorkflowUserIntent.userConfirmedBuild(userMessage)) {
            WarehouseBuildPlan plan = plannerWorkflowSink.planFromDraft(
                    plannerWorkflowSink.getPlanDraft(sessionId));
            if (plan != null) {
                Object pending = slots.get("plannerPendingQuestion");
                String question = pending != null ? pending.toString() : userMessage;
                return Optional.of(warehousePlanOrchestrator.executeConfirmedBuild(plan, question, sessionId));
            }
        }

        if (!HarnessWorkflowUserIntent.userExplicitlyBuildWarehouse(userMessage)) {
            if (isFreshUserAsk(request) && !AskWarehousePreferences.autoCreateWarehouse(slots)) {
                if (delegatePlanToGraph()) {
                    markSkippedWarehouseSteps(sessionId);
                    prepareAnalyticsAgentRun(sessionId, userMessage, "问数：Graph 编排…", null);
                    AskExploreTraceLog.harnessWorkflow(sessionId, "graphPrimary", "lightAsk", "skip harness plan()");
                    return Optional.empty();
                }
                AnalyticsExecution lightPeek = analyticsExecutionService.plan(
                        userMessage, readPreviousQuery(sessionId));
                if (metricResolved(lightPeek)) {
                    markSkippedWarehouseSteps(sessionId);
                    prepareAnalyticsAgentRun(sessionId, userMessage, "轻量问数：正在查询…", lightPeek);
                    AskExploreTraceLog.harnessWorkflow(sessionId, "lightAsk", "run", "autoCreateWarehouse=false");
                    return Optional.empty();
                }
            }
            if (isFreshUserAsk(request)) {
                if (tryCheckAndRunImmediately(request)) {
                    AskExploreTraceLog.harnessWorkflow(sessionId, "tryCheckAndRunImmediately", "pass", "delegate to analytics agent");
                    return Optional.empty();
                }
                AskExploreTraceLog.harnessWorkflow(sessionId, "tryCheckAndRunImmediately", "fail",
                        "metric not resolved after plan()");
            }
            Optional<AgentResponse> metricGate = tryMetricClarifyBeforeWarehouse(request);
            if (metricGate.isPresent()) {
                AskExploreTraceLog.harnessWorkflow(sessionId, "tryMetricClarifyBeforeWarehouse", "block",
                        "return clarification to user");
                return metricGate;
            }
            AnalyticsExecution pipelinePeek = analyticsExecutionService.plan(
                    userMessage, readPreviousQuery(sessionId));
            if (!pipelinePeek.isClarify() && metricResolved(pipelinePeek)
                    && pipelinePeek.getQuery() != null && pipelinePeek.getQuery().isExploreQuery()
                    && !pipelinePeek.isRequiresWarehouse()) {
                if (!AskWarehousePreferences.autoCreateWarehouse(slots)) {
                    markSkippedWarehouseSteps(sessionId);
                }
                plannerWorkflowSink.updateStep(sessionId, "readiness", "success",
                        "探索问数（ODS/数仓字段）", Map.of("ephemeralExplore", true));
                if (tryCheckAndRunImmediately(request)) {
                    return Optional.empty();
                }
                prepareAnalyticsAgentRun(sessionId, userMessage, "探索问数：正在查询…", pipelinePeek);
                return Optional.empty();
            }
            if (isFreshUserAsk(request) && delegatePlanToGraph()
                    && metricResolved(pipelinePeek) && !pipelinePeek.isRequiresWarehouse()
                    && askReadyProperties.isAutoWarehousePipelineAfterAsk()) {
                prepareAnalyticsAgentRun(sessionId, userMessage, "问数：Graph 编排…", pipelinePeek);
                AskExploreTraceLog.harnessWorkflow(sessionId, "graphPrimary", "askFirst",
                        "autoWarehousePipelineAfterAsk; execute before ETL");
                return Optional.empty();
            }
            if (isFreshUserAsk(request) && delegatePlanToGraph()) {
                AskExploreTraceLog.harnessWorkflow(sessionId, "graphPrimary", "freshAsk",
                        "warehouse path; plan+execute in graph only");
            }
        }

        String readinessSpan = workflowTraceService.openSpan(sessionId, "planner_readiness", "数据就绪评估",
                WorkflowTraceContext.currentParentId(), Map.of("agent", "PLANNER"));
        plannerWorkflowSink.updateStep(sessionId, "readiness", "running", "评估数据分层与可答性…", Map.of());
        String ragQuery = conversationContextService.resolveRagQuery(sessionId, userMessage);
        AnalyticsReadinessDecision decision = analyticsReadinessService.evaluate(userMessage, ragQuery);
        AskExploreTraceLog.harnessWorkflow(sessionId, "readiness", decision.getOutcome().name(),
                "preferredDatasetId=" + decision.getPreferredDatasetId());
        flywheelEventRecorder.recordReadiness(userMessage, sessionId, decision.getOutcome().name(),
                decision.getPreferredDatasetId());
        if (decision.getOutcome() == AnalyticsReadinessDecision.Outcome.PROCEED) {
            if (decision.getPreferredDatasetId() != null) {
                harnessSessionService.mergeSlots(sessionId,
                        Map.of("activeDatasetId", decision.getPreferredDatasetId(),
                                "plannerLastAction", "REUSE"));
                plannerWorkflowSink.updateStep(sessionId, "readiness", "success",
                        "复用数据集 #" + decision.getPreferredDatasetId(), Map.of("datasetId", decision.getPreferredDatasetId()));
            } else {
                plannerWorkflowSink.updateStep(sessionId, "readiness", "success", "数据已就绪", Map.of());
            }
            Map<String, Object> meta = planMeta(decision);
            workflowTraceService.closeSpan(sessionId, readinessSpan, "success", "PROCEED · " + planAction(decision), meta);
            if (!AskWarehousePreferences.autoCreateWarehouse(slots)) {
                markSkippedWarehouseSteps(sessionId);
            }
            harnessSessionService.mergeSlots(sessionId, Map.of("plannerPendingQuestion", userMessage));
            Optional<AgentResponse> finalGate = validateReadyToExecuteAsk(sessionId, userMessage, false);
            if (finalGate.isPresent()) {
                workflowTraceService.closeSpan(sessionId, readinessSpan, "success", "blocked", planMeta(decision));
                return finalGate;
            }
            if (isFreshUserAsk(request)) {
                workflowTraceService.closeSpan(sessionId, readinessSpan, "success", "check and run", planMeta(decision));
                if (delegatePlanToGraph()) {
                    prepareAnalyticsAgentRun(sessionId, userMessage, "问数：Graph 编排…", null);
                } else {
                    AnalyticsExecution planned = analyticsExecutionService.plan(userMessage, readPreviousQuery(sessionId));
                    prepareAnalyticsAgentRun(sessionId, userMessage, "问数：检查通过，正在查询…", planned);
                }
                return Optional.empty();
            }
            harnessSessionService.mergeSlots(sessionId, Map.of(
                    WorkflowRunCoordinator.SLOT_AWAITING_ASK_CONFIRM, true));
            plannerWorkflowSink.updateStep(sessionId, "analytics_chart", "waiting_user",
                    "可执行问数", Map.of("readyToExecute", true, "canRetryConfirm", true));
            return Optional.of(buildAskReadyResponse(userMessage));
        }
        workflowTraceService.closeSpan(sessionId, readinessSpan, "success", decision.getOutcome().name(), planMeta(decision));
        if (HarnessWorkflowUserIntent.userExplicitlyBuildWarehouse(userMessage)) {
            if (lightAskMode(slots, userMessage)) {
                AskExploreTraceLog.harnessWorkflow(sessionId, "lightAsk", "ignore-explicit-build", userMessage);
                return dispatchLightAsk(request);
            }
            plannerWorkflowSink.updateStep(sessionId, "readiness", "success", "用户要求建仓", Map.of());
            return Optional.of(warehousePlanOrchestrator.respondForAnalyticsPlanner(
                    decision, userMessage, sessionId));
        }
        if (!AskWarehousePreferences.autoCreateWarehouse(slots)) {
            markSkippedWarehouseSteps(sessionId);
            AnalyticsExecution lightPlan = analyticsExecutionService.plan(userMessage, readPreviousQuery(sessionId));
            if (metricResolved(lightPlan)) {
                prepareAnalyticsAgentRun(sessionId, userMessage, "轻量问数：正在查询…", lightPlan);
                plannerWorkflowSink.updateStep(sessionId, "readiness", "success",
                        "轻量问数（已关闭自动建仓）", Map.of("ephemeral", true));
                return Optional.empty();
            }
            if (tryCheckAndRunImmediately(request)) {
                plannerWorkflowSink.updateStep(sessionId, "readiness", "success",
                        "轻量问数（已关闭自动建仓）", Map.of("ephemeral", true));
                return Optional.empty();
            }
        }
        if (AskWarehousePreferences.autoCreateWarehouse(slots)) {
            plannerWorkflowSink.updateStep(sessionId, "readiness", "success", "需建仓后再问数", Map.of());
            return Optional.of(warehousePlanOrchestrator.respondForAnalyticsPlanner(
                    decision, userMessage, sessionId));
        }
        plannerWorkflowSink.updateStep(sessionId, "readiness", "success", "前置条件未满足", Map.of());
        return Optional.of(buildPrerequisitesBlockedResponse(sessionId, userMessage, decision, false));
    }

    /**
     * 未匹配已发布指标时，不得静默进入建仓/ETL；仅澄清指标，不与「确认建仓」混在同一条回复里。
     */
    private Optional<AgentResponse> tryMetricClarifyBeforeWarehouse(AgentRequest request) {
        String sessionId = request.getSessionId();
        AnalyticsQuery previous = readPreviousQuery(sessionId);
        AnalyticsExecution execution = analyticsExecutionService.plan(request.getUserMessage(), previous);
        logPlanSnapshot(sessionId, "metricGate", execution);
        if (execution.isMarkVerified()) {
            AskExploreTraceLog.metricGate(sessionId, true, "markVerified");
            return Optional.empty();
        }
        if (!execution.isClarify() && metricResolved(execution)) {
            workflowRunCoordinator.clearAwaitingClarify(sessionId);
            AskExploreTraceLog.metricGate(sessionId, true, metricResolvedReason(execution));
            return Optional.empty();
        }
        AskExploreTraceLog.metricGate(sessionId, false, execution.isClarify()
                ? "clarify: " + execution.getMessage()
                : "query not resolved");
        List<String> candidates = execution.getCandidates() == null ? List.of() : execution.getCandidates();
        String userFacing = resolveClarifyUserFacing(execution, request.getUserMessage(), candidates);
        String gateReason = execution.getClarifyCategory() != null ? execution.getClarifyCategory() : "metric";
        plannerWorkflowSink.updateStep(sessionId, "readiness", "success",
                "PLAN_LLM_FAILED".equals(gateReason) ? "规划失败" : "待明确指标", Map.of());
        plannerWorkflowSink.updateStep(sessionId, "plan", "skipped", "指标澄清后再评估入仓", Map.of());
        markSkippedWarehouseSteps(sessionId);
        plannerWorkflowSink.updateStep(sessionId, "clarify", "waiting_user", userFacing, Map.of("reason", gateReason));
        plannerWorkflowSink.updateStep(sessionId, "analytics_chart", "waiting_user",
                "待补齐指标", Map.of("canRetryConfirm", true));
        workflowRunCoordinator.markAwaitingClarify(sessionId);
        harnessSessionService.mergeSlots(sessionId, Map.of(
                WorkflowRunCoordinator.SLOT_AWAITING_BUILD_CONFIRM, false,
                WorkflowRunCoordinator.SLOT_AWAITING_ASK_CONFIRM, false,
                "plannerPendingQuestion", request.getUserMessage()));

        List<ConversationEvent> events = new ArrayList<>();
        events.add(ConversationEvent.builder()
                .type("clarification_required")
                .payload(AskClarifyPayload.forEvent(userFacing, candidates, execution))
                .build());

        return Optional.of(AgentResponse.builder()
                .replyText(userFacing)
                .agentUsed(AgentType.ANALYTICS)
                .events(events)
                .build());
    }

    /** 「确认问数」或就绪检查：指标 + 分层均通过才允许执行 Analytics。 */
    private Optional<AgentResponse> validateReadyToExecuteAsk(String sessionId, String userMessage, boolean onConfirmClick) {
        if (!StringUtils.hasText(userMessage)) {
            return Optional.of(blockedAskReply(sessionId, userMessage, "没有待确认的问数问题，请先在对话中提问。", "missing_question"));
        }
        AnalyticsExecution execution = analyticsExecutionService.plan(userMessage, readPreviousQuery(sessionId));
        if (!metricResolved(execution)) {
            List<String> candidates = execution.getCandidates() == null ? List.of() : execution.getCandidates();
            String detail = resolveClarifyUserFacing(execution, userMessage, candidates);
            String text = onConfirmClick ? "检查后仍无法执行问数。\n\n" + detail : detail;
            return Optional.of(buildMetricBlockedResponse(sessionId, userMessage, text, candidates, execution));
        }
        Map<String, Object> slots = harnessSessionService.getSlots(sessionId);
        if (!AskWarehousePreferences.autoCreateWarehouse(slots) && metricResolved(execution)) {
            return Optional.empty();
        }
        String ragQuery = conversationContextService.resolveRagQuery(sessionId, userMessage);
        AnalyticsReadinessDecision decision = analyticsReadinessService.evaluate(userMessage, ragQuery);
        if (decision.getOutcome() == AnalyticsReadinessDecision.Outcome.PROCEED) {
            if (decision.getPreferredDatasetId() != null) {
                harnessSessionService.mergeSlots(sessionId,
                        Map.of("activeDatasetId", decision.getPreferredDatasetId()));
            }
            return Optional.empty();
        }
        if (execution.getQuery() != null && execution.getQuery().isExploreQuery()
                && !execution.isRequiresWarehouse()) {
            return Optional.empty();
        }
        if (!AskWarehousePreferences.autoCreateWarehouse(slots) && metricResolved(execution)) {
            return Optional.empty();
        }
        String text = onConfirmClick
                ? AskPrerequisitesMessages.dataPrerequisitesOnRetry(decision.getPlan(), decision.getOutcome())
                : AskPrerequisitesMessages.dataPrerequisites(decision.getPlan(), decision.getOutcome());
        return Optional.of(buildPrerequisitesBlockedResponse(sessionId, userMessage, decision, onConfirmClick, text));
    }

    private static void logPlanSnapshot(String sessionId, String tag, AnalyticsExecution execution) {
        if (execution == null) {
            AskExploreTraceLog.harnessWorkflow(sessionId, tag, "null-execution", "");
            return;
        }
        AnalyticsQuery q = execution.getQuery();
        String detail = "clarify=" + execution.isClarify()
                + " success=" + execution.isSuccess()
                + " explore=" + (q != null && q.isExploreQuery())
                + " datasetId=" + (q == null ? null : q.getDatasetId())
                + " metric=" + (q == null ? null : q.getMetricCode())
                + " msg=" + (execution.getMessage() == null ? "" : execution.getMessage());
        AskExploreTraceLog.harnessWorkflow(sessionId, tag, "plan-snapshot", detail);
    }

    private static String metricResolvedReason(AnalyticsExecution execution) {
        if (execution.isMarkVerified()) {
            return "markVerified";
        }
        if (execution.isClarify()) {
            return "clarify";
        }
        AnalyticsQuery q = execution.getQuery();
        if (q == null) {
            return "no-query";
        }
        if (q.isExploreQuery()) {
            boolean measures = q.getAdHocMeasures() != null && !q.getAdHocMeasures().isEmpty();
            return "exploreQuery measures=" + measures;
        }
        return "metricCode=" + q.getMetricCode();
    }

    private static boolean metricResolved(AnalyticsExecution execution) {
        if (execution.isMarkVerified()) {
            return true;
        }
        if (execution.isClarify()) {
            return false;
        }
        if (execution.getQuery() == null) {
            return false;
        }
        if (execution.getQuery().isExploreQuery()) {
            boolean measures = execution.getQuery().getAdHocMeasures() != null
                    && !execution.getQuery().getAdHocMeasures().isEmpty();
            boolean sqlOverride = StringUtils.hasText(execution.getQuery().getExploreSqlOverride());
            return measures || sqlOverride;
        }
        return StringUtils.hasText(execution.getQuery().getMetricCode());
    }

    private String resolveClarifyUserFacing(AnalyticsExecution execution, String question,
                                            List<String> candidates) {
        if (execution != null && org.springframework.util.StringUtils.hasText(execution.getClarifyCategory())) {
            if (org.springframework.util.StringUtils.hasText(execution.getClarifyPrimaryMessage())) {
                String primary = execution.getClarifyPrimaryMessage();
                String secondary = execution.getClarifySecondaryMessage();
                if (org.springframework.util.StringUtils.hasText(secondary)) {
                    return primary + "\n\n" + secondary.trim();
                }
                return primary;
            }
            if (org.springframework.util.StringUtils.hasText(execution.getUserMessage())) {
                return execution.getUserMessage();
            }
        }
        if (execution != null && execution.getUserMessage() != null && execution.getUserMessage().length() > 40) {
            return execution.getUserMessage();
        }
        return metricAskClarifyService.formatUserMessage(question, candidates);
    }

    private AgentResponse buildMetricBlockedResponse(String sessionId, String userMessage, String text,
                                                     List<String> candidates, AnalyticsExecution execution) {
        String clarifyReason = execution != null && execution.getClarifyCategory() != null
                ? execution.getClarifyCategory()
                : "metric";
        plannerWorkflowSink.updateStep(sessionId, "readiness", "success",
                "PLAN_LLM_FAILED".equals(clarifyReason) ? "规划失败" : "指标未就绪", Map.of());
        plannerWorkflowSink.updateStep(sessionId, "plan", "skipped", "待澄清", Map.of());
        markSkippedWarehouseSteps(sessionId);
        plannerWorkflowSink.updateStep(sessionId, "clarify", "waiting_user", text, Map.of("reason", clarifyReason));
        plannerWorkflowSink.updateStep(sessionId, "analytics_chart", "waiting_user",
                "待澄清", Map.of("canRetryConfirm", true));
        workflowRunCoordinator.markAwaitingClarify(sessionId);
        harnessSessionService.mergeSlots(sessionId, Map.of(
                WorkflowRunCoordinator.SLOT_AWAITING_ASK_CONFIRM, false,
                WorkflowRunCoordinator.SLOT_AWAITING_BUILD_CONFIRM, false,
                "plannerPendingQuestion", userMessage));
        return AgentResponse.builder()
                .replyText(text)
                .agentUsed(AgentType.ANALYTICS)
                .events(List.of(
                        ConversationEvent.builder()
                                .type("clarification_required")
                                .payload(AskClarifyPayload.forEvent(text, candidates, execution))
                                .build()))
                .build();
    }

    private AgentResponse buildPrerequisitesBlockedResponse(String sessionId, String userMessage,
                                                            AnalyticsReadinessDecision decision,
                                                            boolean onConfirmClick) {
        String text = AskPrerequisitesMessages.dataPrerequisites(decision.getPlan(), decision.getOutcome());
        return buildPrerequisitesBlockedResponse(sessionId, userMessage, decision, onConfirmClick, text);
    }

    private AgentResponse buildPrerequisitesBlockedResponse(String sessionId, String userMessage,
                                                            AnalyticsReadinessDecision decision,
                                                            boolean onConfirmClick, String text) {
        WarehouseBuildPlan plan = decision.getPlan();
        if (plan != null) {
            plannerWorkflowSink.storePlanDraft(sessionId, plan);
            plannerWorkflowSink.updateStep(sessionId, "plan", "success",
                    plan.getAction() != null ? plan.getAction() : "待补齐", Map.of());
        } else {
            plannerWorkflowSink.updateStep(sessionId, "plan", "skipped", "待补齐条件", Map.of());
        }
        markSkippedWarehouseSteps(sessionId);
        plannerWorkflowSink.updateStep(sessionId, "clarify", "waiting_user", text,
                Map.of("reason", "prerequisites", "onConfirmRetry", onConfirmClick));
        plannerWorkflowSink.updateStep(sessionId, "analytics_chart", "waiting_user",
                "待补齐条件", Map.of("canRetryConfirm", true));
        workflowRunCoordinator.markAwaitingClarify(sessionId);
        harnessSessionService.mergeSlots(sessionId, Map.of(
                WorkflowRunCoordinator.SLOT_AWAITING_ASK_CONFIRM, false,
                WorkflowRunCoordinator.SLOT_AWAITING_BUILD_CONFIRM, false,
                "plannerPendingQuestion", userMessage));
        List<ConversationEvent> events = new ArrayList<>();
        events.add(ConversationEvent.builder()
                .type("prerequisites_required")
                .payload(Map.of(
                        "message", text,
                        "outcome", decision.getOutcome().name(),
                        "reason", "data_not_ready"))
                .build());
        events.add(ConversationEvent.builder()
                .type("clarification_required")
                .payload(Map.of("message", text, "reason", "prerequisites"))
                .build());
        return AgentResponse.builder()
                .replyText(text)
                .agentUsed(AgentType.ANALYTICS)
                .events(events)
                .build();
    }

    private AgentResponse blockedAskReply(String sessionId, String userMessage, String text, String reason) {
        harnessSessionService.mergeSlots(sessionId, Map.of(
                WorkflowRunCoordinator.SLOT_AWAITING_ASK_CONFIRM, false,
                "plannerPendingQuestion", userMessage != null ? userMessage : ""));
        return AgentResponse.builder()
                .replyText(text)
                .agentUsed(AgentType.ANALYTICS)
                .events(List.of(ConversationEvent.builder()
                        .type("clarification_required")
                        .payload(Map.of("message", text, "reason", reason))
                        .build()))
                .build();
    }

    private AnalyticsQuery readPreviousQuery(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        Object raw = harnessSessionService.getSlots(sessionId).get(QUERY_SLOT);
        if (raw == null) {
            return null;
        }
        try {
            return objectMapper.convertValue(raw, AnalyticsQuery.class);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private void markSkippedWarehouseSteps(String sessionId) {
        plannerWorkflowSink.updateStep(sessionId, "plan", "skipped", "无需新建 ETL", Map.of());
        plannerWorkflowSink.updateStep(sessionId, "etl_draft", "skipped", null, Map.of());
        plannerWorkflowSink.updateStep(sessionId, "approval", "skipped", null, Map.of());
        plannerWorkflowSink.updateStep(sessionId, "etl_run", "skipped", null, Map.of());
    }

    private static String planAction(AnalyticsReadinessDecision decision) {
        return decision.getPlan() != null && decision.getPlan().getAction() != null
                ? decision.getPlan().getAction() : "";
    }

    private static AgentResponse buildAskReadyResponse(String userMessage) {
        String hint = AskPrerequisitesMessages.askReadyConfirmHint();
        return AgentResponse.builder()
                .replyText(hint)
                .agentUsed(AgentType.ANALYTICS)
                .events(List.of(ConversationEvent.builder()
                        .type("ask_confirmation_required")
                        .payload(Map.of("hint", hint, "question", userMessage))
                        .build()))
                .build();
    }

    private static boolean isConfirmExecuteAsk(AgentRequest request) {
        return request.getConstraints() != null
                && Boolean.TRUE.equals(request.getConstraints().get("confirmExecuteAsk"));
    }

    private static boolean isRecheckAskOnly(AgentRequest request) {
        return request.getConstraints() != null
                && Boolean.TRUE.equals(request.getConstraints().get("recheckAskOnly"));
    }

    private static String resolvePendingQuestion(Map<String, Object> slots, String fallback) {
        Object pending = slots.get("plannerPendingQuestion");
        if (pending != null && StringUtils.hasText(pending.toString())) {
            return pending.toString().trim();
        }
        return fallback;
    }

    private static boolean isFreshUserAsk(AgentRequest request) {
        return !isConfirmExecuteAsk(request) && !isRecheckAskOnly(request);
    }

    /**
     * 新问题：先 plan 检查维度/指标，能跑则立刻交给 Analytics 执行（含探索问数、无已发布指标）。
     */
    private boolean delegatePlanToGraph() {
        return analyticsProperties.isAskWorkflowGraphEnabled();
    }

    private boolean tryCheckAndRunImmediately(AgentRequest request) {
        String sessionId = request.getSessionId();
        String userMessage = request.getUserMessage();
        if (delegatePlanToGraph()) {
            Map<String, Object> askSlots = harnessSessionService.getSlots(sessionId);
            if (!AskWarehousePreferences.autoCreateWarehouse(askSlots)) {
                harnessSessionService.mergeSlots(sessionId, Map.of("plannerPendingQuestion", userMessage));
                prepareAnalyticsAgentRun(sessionId, userMessage, "问数：Graph 编排…", null);
                return true;
            }
            if (askReadyProperties.isAutoWarehousePipelineAfterAsk()) {
                AnalyticsExecution execution = analyticsExecutionService.plan(
                        userMessage, readPreviousQuery(sessionId));
                logPlanSnapshot(sessionId, "immediateRun-graph", execution);
                if (metricResolved(execution) && !execution.isRequiresWarehouse()) {
                    harnessSessionService.mergeSlots(sessionId, Map.of("plannerPendingQuestion", userMessage));
                    prepareAnalyticsAgentRun(sessionId, userMessage, "问数：Graph 编排…", execution);
                    return true;
                }
            }
            return false;
        }
        AnalyticsExecution execution = analyticsExecutionService.plan(userMessage, readPreviousQuery(sessionId));
        logPlanSnapshot(sessionId, "immediateRun", execution);
        if (!metricResolved(execution)) {
            AskExploreTraceLog.metricGate(sessionId, false, "immediateRun: " + metricResolvedReason(execution));
            return false;
        }
        harnessSessionService.mergeSlots(sessionId, Map.of("plannerPendingQuestion", userMessage));
        boolean explore = execution.getQuery() != null && execution.getQuery().isExploreQuery();
        if (explore) {
            flywheelEventRecorder.recordReadiness(userMessage, sessionId, "PROCEED", execution.getQuery().getDatasetId());
            prepareAnalyticsAgentRun(sessionId, userMessage, "问数：检查通过，正在查询…", execution);
            return true;
        }
        Map<String, Object> slots = harnessSessionService.getSlots(sessionId);
        if (!AskWarehousePreferences.autoCreateWarehouse(slots)) {
            flywheelEventRecorder.recordReadiness(userMessage, sessionId, "LIGHT_ASK", execution.getQuery() != null
                    ? execution.getQuery().getDatasetId() : null);
            prepareAnalyticsAgentRun(sessionId, userMessage, "轻量问数：正在查询…", execution);
            return true;
        }
        String ragQuery = conversationContextService.resolveRagQuery(sessionId, userMessage);
        AnalyticsReadinessDecision decision = analyticsReadinessService.evaluate(userMessage, ragQuery);
        flywheelEventRecorder.recordReadiness(userMessage, sessionId, decision.getOutcome().name(),
                decision.getPreferredDatasetId());
        if (decision.getOutcome() != AnalyticsReadinessDecision.Outcome.PROCEED) {
            return false;
        }
        if (decision.getPreferredDatasetId() != null) {
            harnessSessionService.mergeSlots(sessionId,
                    Map.of("activeDatasetId", decision.getPreferredDatasetId(), "plannerLastAction", "REUSE"));
        }
        prepareAnalyticsAgentRun(sessionId, userMessage, "问数：检查通过，正在查询…", execution);
        return true;
    }

    private void prepareAnalyticsAgentRun(String sessionId, String userMessage, String detail,
                                          AnalyticsExecution execution) {
        boolean autoWarehouse =
                AskWarehousePreferences.autoCreateWarehouse(harnessSessionService.getSlots(sessionId));
        if (execution != null && execution.getQuery() != null) {
            if (!autoWarehouse) {
                execution.getQuery().setEphemeralAsk(true);
            }
            harnessSessionService.mergeSlots(sessionId, Map.of(
                    QUERY_SLOT, objectMapper.convertValue(execution.getQuery(), Map.class)));
        }
        harnessSessionService.mergeSlots(sessionId, Map.of(
                WorkflowRunCoordinator.SLOT_AWAITING_ASK_CONFIRM, false,
                WorkflowRunCoordinator.SLOT_AWAITING_CLARIFY, false,
                "plannerPendingQuestion", userMessage));
        plannerWorkflowSink.updateStep(sessionId, "readiness", "success",
                "问数口径已识别", Map.of("autoExecute", true, "explore", execution != null
                        && execution.getQuery() != null && execution.getQuery().isExploreQuery()));
        plannerWorkflowSink.updateStep(sessionId, "clarify", "skipped", "问数口径已识别", Map.of());
        if (autoWarehouse) {
            plannerWorkflowSink.updateStep(sessionId, "plan", "pending", "准备生成入仓规划…", Map.of());
            plannerWorkflowSink.updateStep(sessionId, "etl_draft", "pending", "问数完成后生成清洗 DAG…", Map.of());
            plannerWorkflowSink.updateStep(sessionId, "approval", "pending", "等待提交审批", Map.of());
            plannerWorkflowSink.updateStep(sessionId, "etl_run", "pending", "等待 FULL 运行", Map.of());
        } else {
            plannerWorkflowSink.updateStep(sessionId, "plan", "skipped", "轻量问数（未入仓）",
                    Map.of("ephemeral", true));
            plannerWorkflowSink.updateStep(sessionId, "etl_draft", "skipped", null, Map.of());
            plannerWorkflowSink.updateStep(sessionId, "approval", "skipped", null, Map.of());
            plannerWorkflowSink.updateStep(sessionId, "etl_run", "skipped", null, Map.of());
        }
        plannerWorkflowSink.updateStep(sessionId, "bi_dashboard", "pending", "问数完成后生成看板", Map.of());
        plannerWorkflowSink.updateStep(sessionId, "analytics_chart", "running", detail, Map.of());
        workflowRunCoordinator.clearAwaitingClarify(sessionId);
    }

    private static AgentResponse buildRecheckOkResponse(String userMessage) {
        String hint = AskPrerequisitesMessages.askRecheckOkHint();
        return AgentResponse.builder()
                .replyText(hint)
                .agentUsed(AgentType.ANALYTICS)
                .events(List.of(ConversationEvent.builder()
                        .type("ask_recheck_ok")
                        .payload(Map.of("hint", hint, "question", userMessage, "readyToExecute", true))
                        .build()))
                .build();
    }

    private static Map<String, Object> planMeta(AnalyticsReadinessDecision decision) {
        Map<String, Object> meta = new HashMap<>();
        if (decision.getPlan() != null) {
            var p = decision.getPlan();
            meta.put("action", p.getAction());
            meta.put("confidence", p.getConfidence());
            meta.put("startLayer", p.getStartLayer());
            meta.put("buildLayers", p.getBuildLayers());
            meta.put("missingLayers", p.getMissingLayers());
            meta.put("warehouseIntent", p.getWarehouseIntent());
        }
        meta.put("outcome", decision.getOutcome().name());
        return meta;
    }

    private static boolean lightAskMode(Map<String, Object> slots, String userMessage) {
        return !AskWarehousePreferences.autoCreateWarehouse(slots);
    }

    /**
     * 轻量问数：跳过数仓分层就绪评估与「确认建仓」，直接交给 Analytics 执行（失败由 Agent 澄清）。
     */
    private boolean shouldEnterLightAskNow(AgentRequest request, Map<String, Object> slots) {
        if (!lightAskMode(slots, request.getUserMessage())) {
            return false;
        }
        if (isConfirmExecuteAsk(request) || isRecheckAskOnly(request)) {
            return false;
        }
        if (Boolean.TRUE.equals(slots.get(WorkflowRunCoordinator.SLOT_AWAITING_BUILD_CONFIRM))
                && HarnessWorkflowUserIntent.userConfirmedBuild(request.getUserMessage())) {
            return false;
        }
        return true;
    }

    private Optional<AgentResponse> dispatchLightAsk(AgentRequest request) {
        String sessionId = request.getSessionId();
        String userMessage = request.getUserMessage();
        harnessSessionService.mergeSlots(sessionId, Map.of(
                WorkflowRunCoordinator.SLOT_AWAITING_BUILD_CONFIRM, false,
                WorkflowRunCoordinator.SLOT_AWAITING_ASK_CONFIRM, false,
                WorkflowRunCoordinator.SLOT_AWAITING_CLARIFY, false));
        AnalyticsExecution execution = analyticsExecutionService.plan(userMessage, readPreviousQuery(sessionId));
        logPlanSnapshot(sessionId, "lightAsk", execution);
        if (execution.isClarify()) {
            return tryMetricClarifyBeforeWarehouse(request);
        }
        markSkippedWarehouseSteps(sessionId);
        prepareAnalyticsAgentRun(sessionId, userMessage, "轻量问数：正在查询…", execution);
        AskExploreTraceLog.harnessWorkflow(sessionId, "lightAsk", "bypass-readiness", "autoCreateWarehouse=false");
        return Optional.empty();
    }
}