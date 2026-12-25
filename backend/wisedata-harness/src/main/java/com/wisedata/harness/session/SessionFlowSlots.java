package com.wisedata.harness.session;

import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 会话内问数衍生的 ETL 流程 ID 列表（用于问数会话「一并提交」等） */
public final class SessionFlowSlots {

    public static final String SLOT = "sessionFlowIds";

    private SessionFlowSlots() {
    }

    public static void track(HarnessSessionService svc, String sessionId, Long flowId) {
        if (svc == null || flowId == null || !StringUtils.hasText(sessionId)) {
            return;
        }
        Set<Long> ids = new LinkedHashSet<>(list(svc, sessionId));
        ids.add(flowId);
        List<Long> next = new ArrayList<>(ids);
        svc.mergeSlots(sessionId, Map.of(SLOT, next));
    }

    @SuppressWarnings("unchecked")
    public static List<Long> list(HarnessSessionService svc, String sessionId) {
        if (svc == null || !StringUtils.hasText(sessionId)) {
            return List.of();
        }
        Object raw = svc.getSlots(sessionId).get(SLOT);
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<Long> out = new ArrayList<>();
        for (Object o : list) {
            if (o instanceof Number n) {
                out.add(n.longValue());
            }
        }
        return out;
    }
}