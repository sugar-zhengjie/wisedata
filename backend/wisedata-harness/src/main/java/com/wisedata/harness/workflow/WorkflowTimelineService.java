package com.wisedata.harness.workflow;

import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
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

    private final HarnessSessionService harnessSessionService;
    private final org.springframework.beans.factory.ObjectProvider<WorkflowTraceService> workflowTraceService;

    public void beginRun(String sessionId, String userMessage) {
        List<Map<String, Object>> steps = defaultSteps();
        touch(steps, "understand", "success", summarize(userMessage), Map.of());
        Map<String, Object> slots = new LinkedHashMap<>();
        slots.put(SLOT_TIMELINE, steps);
        slots.put(SLOT_PLAN_DRAFT, null);
        harnessSessionService.mergeSlots(sessionId, slots);
        WorkflowTraceService trace = workflowTraceService.getIfAvailable();
        if (trace != null) {
            trace.reset(sessionId);
            trace.record(sessionId, "phase", "理解问题", "success", summarize(userMessage), null, Map.of());
        }
    }

    public void updateStep(String sessionId, String stepId, String status, String summary, Map<String, Object> meta) {
        List<Map<String, Object>> steps = timeline(sessionId);
        if (steps.isEmpty()) {
            steps = defaultSteps();
        }
        touch(steps, stepId, status, summary, meta);
        harnessSessionService.mergeSlots(sessionId, Map.of(SLOT_TIMELINE, steps));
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

    private static String summarize(String msg) {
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