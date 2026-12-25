package com.wisedata.harness.session;

import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 按 ETL 流程 ID 冻结问数 DSL，避免会话槽位被后续一问覆盖。
 */
public final class FlowAnalyticsQuerySlots {

    public static final String SLOT = "analyticsQueryByFlowId";

    private FlowAnalyticsQuerySlots() {
    }

    public static void bindQuestion(HarnessSessionService svc, String sessionId, Long flowId, String question) {
        if (svc == null || flowId == null || !StringUtils.hasText(sessionId) || !StringUtils.hasText(question)) {
            return;
        }
        Map<String, Object> next = copyMap(svc.getSlots(sessionId).get(SLOT));
        Map<String, Object> stub = new LinkedHashMap<>();
        stub.put("question", question.trim());
        next.put(String.valueOf(flowId), stub);
        svc.mergeSlots(sessionId, Map.of(SLOT, next));
    }

  public static void bindQuery(HarnessSessionService svc, String sessionId, Long flowId, Object analyticsQuery) {
        if (svc == null || flowId == null || !StringUtils.hasText(sessionId) || analyticsQuery == null) {
            return;
        }
        Map<String, Object> next = copyMap(svc.getSlots(sessionId).get(SLOT));
        if (analyticsQuery instanceof Map<?, ?> m) {
            @SuppressWarnings("unchecked")
            Map<String, Object> query = new LinkedHashMap<>((Map<String, Object>) m);
            next.put(String.valueOf(flowId), query);
        } else {
            next.put(String.valueOf(flowId), Map.of("question", analyticsQuery.toString()));
        }
        svc.mergeSlots(sessionId, Map.of(SLOT, next));
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> get(HarnessSessionService svc, String sessionId, Long flowId) {
        if (svc == null || flowId == null || !StringUtils.hasText(sessionId)) {
            return null;
        }
        Object raw = svc.getSlots(sessionId).get(SLOT);
        if (!(raw instanceof Map<?, ?> map)) {
            return null;
        }
        Object entry = map.get(String.valueOf(flowId));
        if (entry instanceof Map<?, ?> m) {
            return new LinkedHashMap<>((Map<String, Object>) m);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> copyMap(Object raw) {
        if (raw instanceof Map<?, ?> map) {
            return new LinkedHashMap<>((Map<String, Object>) map);
        }
        return new LinkedHashMap<>();
    }
}