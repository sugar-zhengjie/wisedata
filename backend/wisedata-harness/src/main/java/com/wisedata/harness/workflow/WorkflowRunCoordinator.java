package com.wisedata.harness.workflow;

import com.wisedata.core.entity.ConversationMessage;
import com.wisedata.core.warehouse.HarnessWorkflowUserIntent;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.orchestration.RoutedIntent;
import com.wisedata.harness.session.HarnessSessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import com.wisedata.harness.orchestration.AnalyticsDispatchPlanner;
import com.wisedata.harness.orchestration.AnalyticsIntentMatcher;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;

/**
 * 一问一数（问数路由）对应唯一 Workflow；澄清续答不新开 Run。
 */
@Service
@RequiredArgsConstructor
public class WorkflowRunCoordinator {

    public static final String SLOT_LIVE_USER_TURN = "workflowLiveUserTurnIndex";
    public static final String SLOT_AWAITING_CLARIFY = "workflowAwaitingClarify";
    /** 已展示建仓规划，等待用户回复「确认建仓」后才生成 ETL 草案 */
    public static final String SLOT_AWAITING_BUILD_CONFIRM = "workflowAwaitingBuildConfirm";
    /** 指标与分层已就绪，等待用户点击「确认问数」后执行查询 */
    public static final String SLOT_AWAITING_ASK_CONFIRM = "awaitingAskConfirm";
    /** 当前 live Workflow 实例 id（一问一流程） */
    public static final String SLOT_WORKFLOW_RUN_ID = "workflowRunId";
    /** 问数管线判定需先入仓 */
    public static final String SLOT_ASK_REQUIRES_WAREHOUSE = "askRequiresWarehouse";
    public static final String SLOT_ASK_FEASIBILITY_OUTCOME = "askFeasibilityOutcome";

    public static Long parseWorkflowRunId(Map<String, Object> slots) {
        if (slots == null) {
            return null;
        }
        Object raw = slots.get(SLOT_WORKFLOW_RUN_ID);
        if (raw instanceof Number n) {
            return n.longValue();
        }
        if (raw != null) {
            try {
                return Long.parseLong(raw.toString());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    public static Integer parseLiveUserTurnIndex(Map<String, Object> slots) {
        if (slots == null) {
            return null;
        }
        Object raw = slots.get(SLOT_LIVE_USER_TURN);
        if (raw instanceof Number n) {
            return n.intValue();
        }
        if (raw != null) {
            try {
                return Integer.parseInt(raw.toString());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private final HarnessSessionService harnessSessionService;
    private final WorkflowTimelineService workflowTimelineService;
    private final ObjectProvider<AnalyticsDispatchPlanner> analyticsDispatchPlanner;
    private final AnalyticsIntentMatcher analyticsIntentMatcher;

    public void bindAnalyticsTurn(AgentRequest request, RoutedIntent routed) {
        if (isPlannerResume(request) || !StringUtils.hasText(request.getSessionId())) {
            return;
        }
        String sessionId = request.getSessionId();
        int userTurnIndex = countUserMessages(sessionId);
        String message = request.getUserMessage() != null ? request.getUserMessage() : "";
        Integer live = liveUserTurnIndex(sessionId);
        boolean attach = shouldAttachToLiveWorkflow(sessionId, message);
        // 跳过中间若干条用户消息、或新发完整问数：必须归档旧 Workflow，不能仍绑在「第三问」
        if (live != null && userTurnIndex > live) {
            boolean clarifyOnly = userTurnIndex == live + 1 && attach;
            if (!clarifyOnly) {
                attach = false;
            }
        }
        if (attach) {
            if (live == null) {
                int anchor = Math.max(0, userTurnIndex - 1);
                harnessSessionService.mergeSlots(sessionId, Map.of(SLOT_LIVE_USER_TURN, anchor));
            }
            return;
        }
        workflowTimelineService.beginRunForUserTurn(sessionId, message, userTurnIndex);
        AnalyticsDispatchPlanner planner = analyticsDispatchPlanner.getIfAvailable();
        if (planner == null || !planner.appliesTo(routed)) {
            workflowTimelineService.markDirectAnalyticsPath(sessionId);
        }
    }

    /**
     * 仅澄清短答、确认建仓等仍挂在当前 Workflow；新发一问必归档并新开流程。
     */
    private boolean shouldAttachToLiveWorkflow(String sessionId, String message) {
        if (HarnessWorkflowUserIntent.userConfirmedBuild(message)) {
            return !workflowTimelineService.timeline(sessionId).isEmpty();
        }
        Map<String, Object> slots = harnessSessionService.getSlots(sessionId);
        if (Boolean.TRUE.equals(slots.get(SLOT_AWAITING_ASK_CONFIRM))
                || Boolean.TRUE.equals(slots.get(SLOT_AWAITING_BUILD_CONFIRM))) {
            return false;
        }
        if (Boolean.TRUE.equals(slots.get(SLOT_AWAITING_CLARIFY))
                || workflowTimelineService.isClarifyWaitingUser(sessionId)) {
            return !analyticsIntentMatcher.looksLikeFreshAnalyticsQuestion(message);
        }
        if (Boolean.TRUE.equals(slots.get("plannerAwaitingEtl"))) {
            return false;
        }
        return false;
    }

    public void markAwaitingClarify(String sessionId) {
        if (!StringUtils.hasText(sessionId)) {
            return;
        }
        harnessSessionService.mergeSlots(sessionId, Map.of(SLOT_AWAITING_CLARIFY, true));
    }

    public void clearAwaitingClarify(String sessionId) {
        if (!StringUtils.hasText(sessionId)) {
            return;
        }
        harnessSessionService.mergeSlots(sessionId, Map.of(SLOT_AWAITING_CLARIFY, false));
    }

    public Integer liveUserTurnIndex(String sessionId) {
        Object raw = harnessSessionService.getSlots(sessionId).get(SLOT_LIVE_USER_TURN);
        if (raw instanceof Number n) {
            return n.intValue();
        }
        return null;
    }

    /**
     * 用户点某一「轮」的气泡或右侧按钮时，把 live Workflow 切到该轮问题（0-based 用户消息序号）。
     */
    public void focusUserTurn(String sessionId, int userTurnIndex, String question) {
        if (!StringUtils.hasText(sessionId) || !StringUtils.hasText(question)) {
            return;
        }
        String q = question.trim();
        Integer live = liveUserTurnIndex(sessionId);
        if (live == null || live != userTurnIndex) {
            workflowTimelineService.beginRunForUserTurn(sessionId, q, userTurnIndex);
        }
        harnessSessionService.mergeSlots(sessionId, Map.of(
                SLOT_AWAITING_CLARIFY, false,
                SLOT_AWAITING_ASK_CONFIRM, false,
                "plannerPendingQuestion", q));
    }

    private static boolean isPlannerResume(AgentRequest request) {
        if ("planner-resume".equals(request.getTriggerBy()) || "confirm-ask".equals(request.getTriggerBy())) {
            return true;
        }
        return request.getConstraints() != null
                && (Boolean.TRUE.equals(request.getConstraints().get("plannerResume"))
                || Boolean.TRUE.equals(request.getConstraints().get("confirmAskTurn")));
    }

    private int countUserMessages(String sessionKey) {
        List<ConversationMessage> messages = harnessSessionService.listMessages(sessionKey);
        int n = 0;
        for (ConversationMessage m : messages) {
            if ("user".equalsIgnoreCase(m.getRole())) {
                n++;
            }
        }
        return n;
    }
}