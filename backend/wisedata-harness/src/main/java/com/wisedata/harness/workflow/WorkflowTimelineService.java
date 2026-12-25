package com.wisedata.harness.workflow;

import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.harness.session.FlowAnalyticsQuerySlots;
import com.wisedata.harness.session.HarnessSessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class WorkflowTimelineService {

    public static final String SLOT_TIMELINE = "workflowTimeline";
    public static final String SLOT_PLAN_DRAFT = "workflowPlanDraft";
    public static final String SLOT_RUN_HISTORY = "workflowRunHistory";
    private static final int MAX_RUN_HISTORY = 30;

    private final HarnessSessionService harnessSessionService;
    private final org.springframework.beans.factory.ObjectProvider<WorkflowTraceService> workflowTraceService;

    /**
     * 新开一问的 Workflow（由 {@link WorkflowRunCoordinator} 按用户消息序号调用）。
     */
    public void beginRunForUserTurn(String sessionId, String userMessage, int userTurnIndex) {
        long runId = System.nanoTime();
        beginRun(sessionId, userMessage);
        harnessSessionService.mergeSlots(sessionId, Map.of(
                WorkflowRunCoordinator.SLOT_LIVE_USER_TURN, userTurnIndex,
                WorkflowRunCoordinator.SLOT_AWAITING_CLARIFY, false,
                WorkflowRunCoordinator.SLOT_AWAITING_BUILD_CONFIRM, false,
                WorkflowRunCoordinator.SLOT_AWAITING_ASK_CONFIRM, false,
                WorkflowRunCoordinator.SLOT_WORKFLOW_RUN_ID, runId));
        List<Map<String, Object>> steps = timeline(sessionId);
        if (!steps.isEmpty()) {
            touch(steps, "understand", "success", summarize(userMessage),
                    Map.of("userTurnIndex", userTurnIndex, "workflowRunId", runId));
            harnessSessionService.mergeSlots(sessionId, Map.of(SLOT_TIMELINE, steps));
        }
    }

    /** 未启用规划器时，同一 Workflow 内跳过建仓步骤、直接问数出图 */
    public void markDirectAnalyticsPath(String sessionId) {
        List<Map<String, Object>> steps = timeline(sessionId);
        if (steps.isEmpty()) {
            return;
        }
        touch(steps, "readiness", "skipped", "直连问数", Map.of());
        touch(steps, "plan", "skipped", null, Map.of());
        touch(steps, "clarify", "skipped", null, Map.of());
        touch(steps, "etl_draft", "skipped", null, Map.of());
        touch(steps, "approval", "skipped", null, Map.of());
        touch(steps, "etl_run", "skipped", null, Map.of());
        touch(steps, "analytics_chart", "running", "生成图表…", Map.of());
        harnessSessionService.mergeSlots(sessionId, Map.of(SLOT_TIMELINE, steps));
    }

    public boolean isClarifyWaitingUser(String sessionId) {
        for (Map<String, Object> s : timeline(sessionId)) {
            if ("clarify".equals(s.get("id")) && "waiting_user".equals(String.valueOf(s.get("status")))) {
                return true;
            }
        }
        return false;
    }

    private void beginRun(String sessionId, String userMessage) {
        archiveCurrentRunIfAny(sessionId);
        List<Map<String, Object>> steps = defaultSteps();
        String anchor = summarize(userMessage);
        touch(steps, "understand", "success", anchor, Map.of());
        Map<String, Object> slots = new LinkedHashMap<>();
        slots.put(SLOT_TIMELINE, steps);
        slots.put(SLOT_PLAN_DRAFT, null);
        slots.put("plannerFlowId", null);
        slots.put("plannerPendingQuestion", null);
        slots.put("plannerAwaitingEtl", false);
        slots.put("activeFlowId", null);
        harnessSessionService.mergeSlots(sessionId, slots);
        WorkflowTraceService trace = workflowTraceService.getIfAvailable();
        if (trace != null) {
            trace.reset(sessionId);
            trace.record(sessionId, "phase", "理解问题", "success", anchor, null, Map.of());
        }
    }

    /** 与 {@link #beginRun} 写入 understand 摘要、前端锚点共用 */
    public static String anchorKey(String message) {
        return summarize(message);
    }

    /**
     * 按用户消息序号取 Workflow：0=第一条用户消息…；最后一条对应当前 live。
     */
    public Map<String, Object> resolveByUserTurnIndex(String sessionId, int userIndex, int userCount) {
        if (userIndex < 0) {
            return anchorMissView();
        }
        Integer liveTurn = liveUserTurnIndex(sessionId);
        if (liveTurn != null && userIndex == liveTurn) {
            return liveView(sessionId);
        }
        for (Map<String, Object> archived : runHistory(sessionId)) {
            if (userTurnIndexOf(archived) == userIndex) {
                return archivedEntryView(archived);
            }
        }
        if (liveTurn == null && userCount > 0 && userIndex == userCount - 1) {
            return liveView(sessionId);
        }
        // 澄清续答：仅紧挨 live 的下一条用户消息可共用 live（非会话最后一条）
        if (liveTurn != null && userIndex == liveTurn + 1 && userIndex < userCount - 1) {
            return liveView(sessionId);
        }
        return anchorMissView();
    }

    private boolean hasArchivedUserTurn(String sessionId, int userIndex) {
        for (Map<String, Object> archived : runHistory(sessionId)) {
            if (userTurnIndexOf(archived) == userIndex) {
                return true;
            }
        }
        return false;
    }

    private Integer liveUserTurnIndex(String sessionId) {
        Object raw = harnessSessionService.getSlots(sessionId).get(WorkflowRunCoordinator.SLOT_LIVE_USER_TURN);
        if (raw instanceof Number n) {
            return n.intValue();
        }
        return null;
    }

    private static int userTurnIndexOf(Map<String, Object> archived) {
        Object raw = archived.get("userTurnIndex");
        if (raw instanceof Number n) {
            return n.intValue();
        }
        return -1;
    }

    private static Map<String, Object> archivedEntryView(Map<String, Object> archived) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("steps", copyList(archived.get("timeline")));
        view.put("trace", copyList(archived.get("trace")));
        view.put("planDraft", archived.get("planDraft"));
        view.put("archived", true);
        return view;
    }

    private static Map<String, Object> anchorMissView() {
        Map<String, Object> miss = new LinkedHashMap<>();
        miss.put("steps", List.of());
        miss.put("trace", List.of());
        miss.put("planDraft", Map.of());
        miss.put("archived", true);
        miss.put("anchorMiss", true);
        return miss;
    }

    public Map<String, Object> resolveWorkflowView(String sessionId, String anchorQuery) {
        if (!StringUtils.hasText(anchorQuery)) {
            return liveView(sessionId);
        }
        String qKey = anchorKey(anchorQuery);
        String liveKey = anchorKey(understandAnchor(timeline(sessionId)));
        if (StringUtils.hasText(liveKey) && qKey.equals(liveKey)) {
            return liveView(sessionId);
        }
        for (Map<String, Object> archived : runHistory(sessionId)) {
            String a = String.valueOf(archived.getOrDefault("anchor", ""));
            if (anchorMatches(qKey, a)) {
                return archivedEntryView(archived);
            }
        }
        return anchorMissView();
    }

    private Map<String, Object> liveView(String sessionId) {
        WorkflowTraceService trace = workflowTraceService.getIfAvailable();
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("steps", timeline(sessionId));
        view.put("planDraft", getPlanDraft(sessionId));
        view.put("trace", trace != null ? trace.trace(sessionId) : List.of());
        view.put("archived", false);
        return view;
    }

    private void archiveCurrentRunIfAny(String sessionId) {
        List<Map<String, Object>> steps = timeline(sessionId);
        if (steps.isEmpty()) {
            return;
        }
        Map<String, Object> slotsBeforeArchive = harnessSessionService.getSlots(sessionId);
        Long flowId = flowIdFromSteps(steps);
        if (flowId != null) {
            Object query = slotsBeforeArchive.get("analyticsQuery");
            if (query != null) {
                FlowAnalyticsQuerySlots.bindQuery(harnessSessionService, sessionId, flowId, query);
            }
        }
        WorkflowTraceService traceSvc = workflowTraceService.getIfAvailable();
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("anchor", understandAnchor(steps));
        Object turnIdx = slotsBeforeArchive.get(WorkflowRunCoordinator.SLOT_LIVE_USER_TURN);
        int archivedTurn = -1;
        if (turnIdx instanceof Number n) {
            archivedTurn = n.intValue();
            entry.put("userTurnIndex", archivedTurn);
        }
        entry.put("workflowRunId", slotsBeforeArchive.get(WorkflowRunCoordinator.SLOT_WORKFLOW_RUN_ID));
        entry.put("plannerFlowId", slotsBeforeArchive.get("plannerFlowId"));
        entry.put("plannerPendingQuestion", slotsBeforeArchive.get("plannerPendingQuestion"));
        entry.put("timeline", new ArrayList<>(steps));
        entry.put("trace", traceSvc != null ? new ArrayList<>(traceSvc.trace(sessionId)) : List.of());
        entry.put("planDraft", getPlanDraft(sessionId));
        List<Map<String, Object>> history = new ArrayList<>(runHistory(sessionId));
        if (archivedTurn >= 0) {
            final int turn = archivedTurn;
            history.removeIf(e -> {
                Object o = e.get("userTurnIndex");
                return o instanceof Number num && num.intValue() == turn;
            });
        }
        history.add(entry);
        while (history.size() > MAX_RUN_HISTORY) {
            history.removeFirst();
        }
        harnessSessionService.mergeSlots(sessionId, Map.of(SLOT_RUN_HISTORY, history));
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> runHistory(String sessionId) {
        Object raw = harnessSessionService.getSlots(sessionId).get(SLOT_RUN_HISTORY);
        if (!(raw instanceof List<?> list)) {
            return new ArrayList<>();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : list) {
            if (o instanceof Map<?, ?> m) {
                out.add(new LinkedHashMap<>((Map<String, Object>) m));
            }
        }
        return out;
    }

    private static String understandAnchor(List<Map<String, Object>> steps) {
        for (Map<String, Object> s : steps) {
            if ("understand".equals(s.get("id")) && s.get("summary") != null) {
                return s.get("summary").toString();
            }
        }
        return "";
    }

    private static boolean anchorMatches(String queryKey, String storedAnchor) {
        if (!StringUtils.hasText(storedAnchor)) {
            return false;
        }
        String q = queryKey == null ? "" : queryKey.trim();
        String a = anchorKey(storedAnchor);
        return StringUtils.hasText(q) && q.equals(a);
    }

    private static Long flowIdFromSteps(List<Map<String, Object>> steps) {
        for (String id : List.of("etl_run", "approval", "etl_draft")) {
            for (Map<String, Object> s : steps) {
                if (!id.equals(s.get("id")) || !(s.get("meta") instanceof Map<?, ?> raw)) {
                    continue;
                }
                @SuppressWarnings("unchecked")
                Object fid = ((Map<String, Object>) raw).get("flowId");
                if (fid instanceof Number n) {
                    return n.longValue();
                }
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> copyList(Object raw) {
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : list) {
            if (o instanceof Map<?, ?> m) {
                out.add(new LinkedHashMap<>((Map<String, Object>) m));
            }
        }
        return out;
    }

    public void updateStep(String sessionId, String stepId, String status, String summary, Map<String, Object> meta) {
        List<Map<String, Object>> steps = timeline(sessionId);
        if (steps.isEmpty()) {
            steps = defaultSteps();
        }
        if (!stepExists(steps, stepId)) {
            steps.add(step(stepId, stepTitle(stepId), status, summary, meta));
        } else {
            touch(steps, stepId, status, summary, meta);
        }
        harnessSessionService.mergeSlots(sessionId, Map.of(SLOT_TIMELINE, steps));
    }

    private static boolean stepExists(List<Map<String, Object>> steps, String stepId) {
        for (Map<String, Object> s : steps) {
            if (stepId.equals(s.get("id"))) {
                return true;
            }
        }
        return false;
    }

    private static String stepTitle(String stepId) {
        return switch (stepId) {
            case "bi_dashboard" -> "生成看板";
            case "understand" -> "理解问题";
            case "readiness" -> "数据就绪";
            case "plan" -> "建仓规划";
            case "clarify" -> "澄清口径";
            case "etl_draft" -> "生成清洗 DAG";
            case "approval" -> "审批入库";
            case "etl_run" -> "ETL 运行";
            case "analytics_chart" -> "问数与图表";
            default -> stepId;
        };
    }

    /**
     * 同一 flow 的建仓管道步骤写入 live 时间线（若当前 live 属于该 flow）并同步到匹配的 workflowRunHistory 快照。
     */
    public void applyPipelineStepForFlow(String sessionId, Long flowId, String stepId, String status,
                                         String summary, Map<String, Object> meta) {
        if (flowId == null) {
            return;
        }
        List<Map<String, Object>> live = timeline(sessionId);
        if (!live.isEmpty() && flowId.equals(flowIdFromSteps(live))) {
            touch(live, stepId, status, summary, meta);
            harnessSessionService.mergeSlots(sessionId, Map.of(SLOT_TIMELINE, live));
        }
        patchHistoryTimelinesForFlow(sessionId, flowId, stepId, status, summary, meta);
    }

    private void patchHistoryTimelinesForFlow(String sessionId, Long flowId, String stepId, String status,
                                              String summary, Map<String, Object> meta) {
        List<Map<String, Object>> history = runHistory(sessionId);
        boolean changed = false;
        for (Map<String, Object> entry : history) {
            if (!historyEntryForFlow(entry, flowId)) {
                continue;
            }
            Object rawTimeline = entry.get("timeline");
            if (!(rawTimeline instanceof List<?> list)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> steps = (List<Map<String, Object>>) rawTimeline;
            touch(steps, stepId, status, summary, meta);
            changed = true;
        }
        if (changed) {
            harnessSessionService.mergeSlots(sessionId, Map.of(SLOT_RUN_HISTORY, history));
        }
    }

    private boolean historyEntryForFlow(Map<String, Object> entry, Long flowId) {
        Object pf = entry.get("plannerFlowId");
        if (pf instanceof Number n && flowId.equals(n.longValue())) {
            return true;
        }
        Object rawTimeline = entry.get("timeline");
        if (rawTimeline instanceof List<?> list) {
            List<Map<String, Object>> steps = new ArrayList<>();
            for (Object o : list) {
                if (o instanceof Map<?, ?> m) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> step = (Map<String, Object>) m;
                    steps.add(step);
                }
            }
            return flowId.equals(flowIdFromSteps(steps));
        }
        return false;
    }

    public void storePlanDraft(String sessionId, WarehouseBuildPlan plan) {
        if (plan == null) {
            return;
        }
        harnessSessionService.mergeSlots(sessionId, Map.of(SLOT_PLAN_DRAFT, planToMap(plan)));
    }

    public Map<String, Object> getPlanDraft(String sessionId) {
        Object raw = harnessSessionService.getSlots(sessionId).get(SLOT_PLAN_DRAFT);
        if (raw instanceof Map<?, ?> m) {
            @SuppressWarnings("unchecked")
            Map<String, Object> map = (Map<String, Object>) m;
            return new LinkedHashMap<>(map);
        }
        return Map.of();
    }

    public void savePlanDraft(String sessionId, Map<String, Object> patch) {
        Map<String, Object> draft = new LinkedHashMap<>(getPlanDraft(sessionId));
        if (patch != null) {
            draft.putAll(patch);
        }
        harnessSessionService.mergeSlots(sessionId, Map.of(SLOT_PLAN_DRAFT, draft));
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> timeline(String sessionId) {
        Object raw = harnessSessionService.getSlots(sessionId).get(SLOT_TIMELINE);
        if (raw instanceof List<?> list) {
            List<Map<String, Object>> out = new ArrayList<>();
            for (Object o : list) {
                if (o instanceof Map<?, ?> m) {
                    out.add(new LinkedHashMap<>((Map<String, Object>) m));
                }
            }
            return out;
        }
        return List.of();
    }

    public WarehouseBuildPlan planFromDraft(Map<String, Object> draft) {
        if (draft == null || draft.isEmpty()) {
            return null;
        }
        return WarehouseBuildPlan.builder()
                .action(str(draft.get("action")))
                .startDatasetId(longVal(draft.get("startDatasetId")))
                .startLayer(str(draft.get("startLayer")))
                .skipLayers(stringList(draft.get("skipLayers")))
                .missingLayers(stringList(draft.get("missingLayers")))
                .targetLayers(stringList(draft.get("targetLayers")))
                .buildLayers(stringList(draft.get("buildLayers")))
                .reuseDatasetByLayer(longMap(draft.get("reuseDatasetByLayer")))
                .confidence(doubleVal(draft.get("confidence")))
                .needClarify(Boolean.TRUE.equals(draft.get("needClarify")))
                .clarifyHint(str(draft.get("clarifyHint")))
                .evidence(stringList(draft.get("evidence")))
                .biChartType(str(draft.get("biChartType")))
                .biChartDimension(str(draft.get("biChartDimension")))
                .biChartMeasure(str(draft.get("biChartMeasure")))
                .biChartSpecified(Boolean.TRUE.equals(draft.get("biChartSpecified")))
                .build();
    }

    public static Map<String, Object> planToMap(WarehouseBuildPlan plan) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("action", plan.getAction());
        m.put("startDatasetId", plan.getStartDatasetId());
        m.put("startLayer", plan.getStartLayer());
        m.put("skipLayers", plan.getSkipLayers());
        m.put("missingLayers", plan.getMissingLayers());
        m.put("targetLayers", plan.getTargetLayers());
        m.put("buildLayers", plan.getBuildLayers());
        m.put("reuseDatasetByLayer", plan.getReuseDatasetByLayer());
        m.put("confidence", plan.getConfidence());
        m.put("needClarify", plan.isNeedClarify());
        m.put("clarifyHint", plan.getClarifyHint());
        m.put("evidence", plan.getEvidence());
        m.put("biChartType", plan.getBiChartType());
        m.put("biChartDimension", plan.getBiChartDimension());
        m.put("biChartMeasure", plan.getBiChartMeasure());
        m.put("biChartSpecified", plan.isBiChartSpecified());
        return m;
    }

    private static List<Map<String, Object>> defaultSteps() {
        List<Map<String, Object>> steps = new ArrayList<>();
        steps.add(step("understand", "理解问题", "pending", null, null));
        steps.add(step("readiness", "数据就绪", "pending", null, null));
        steps.add(step("plan", "建仓规划", "pending", null, null));
        steps.add(step("clarify", "澄清口径", "skipped", null, null));
        steps.add(step("etl_draft", "生成清洗 DAG", "pending", null, null));
        steps.add(step("approval", "审批入库", "pending", null, null));
        steps.add(step("etl_run", "ETL 运行", "pending", null, null));
        steps.add(step("analytics_chart", "问数与图表", "pending", null, null));
        steps.add(step("bi_dashboard", "生成看板", "pending", null, null));
        return steps;
    }

    private static void touch(List<Map<String, Object>> steps, String id, String status, String summary,
                              Map<String, Object> meta) {
        for (Map<String, Object> s : steps) {
            if (id.equals(s.get("id"))) {
                s.put("status", status);
                if (summary != null) {
                    s.put("summary", summary);
                }
                if (meta != null && !meta.isEmpty()) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> existing = (Map<String, Object>) s.get("meta");
                    Map<String, Object> merged = existing != null ? new LinkedHashMap<>(existing) : new LinkedHashMap<>();
                    merged.putAll(meta);
                    s.put("meta", merged);
                }
                return;
            }
        }
    }

    private static Map<String, Object> step(String id, String title, String status, String summary,
                                            Map<String, Object> meta) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("title", title);
        m.put("status", status);
        if (summary != null) {
            m.put("summary", summary);
        }
        if (meta != null) {
            m.put("meta", meta);
        }
        return m;
    }

    static String summarize(String msg) {
        if (!StringUtils.hasText(msg)) {
            return "";
        }
        String t = msg.trim();
        return t.length() > 80 ? t.substring(0, 80) + "…" : t;
    }

    private static String str(Object o) {
        return o != null ? o.toString() : null;
    }

    private static Long longVal(Object o) {
        if (o instanceof Number n) {
            return n.longValue();
        }
        return null;
    }

    private static double doubleVal(Object o) {
        if (o instanceof Number n) {
            return n.doubleValue();
        }
        return 0;
    }

    @SuppressWarnings("unchecked")
    private static List<String> stringList(Object o) {
        if (o instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        if (o instanceof String s && StringUtils.hasText(s)) {
            return List.of(s.split(",")).stream().map(String::trim).filter(StringUtils::hasText).toList();
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Long> longMap(Object o) {
        if (!(o instanceof Map<?, ?> raw)) {
            return null;
        }
        Map<String, Long> out = new LinkedHashMap<>();
        raw.forEach((k, v) -> {
            if (k != null && v instanceof Number n) {
                out.put(k.toString(), n.longValue());
            }
        });
        return out.isEmpty() ? null : out;
    }
}