package com.wisedata.harness.workflow;

import com.wisedata.common.workflow.WorkflowTraceContext;
import com.wisedata.common.workflow.WorkflowTraceRecorder;
import com.wisedata.harness.session.HarnessSessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

@Service
@RequiredArgsConstructor
public class WorkflowTraceService implements WorkflowTraceRecorder {

    public static final String SLOT_TRACE = "workflowTrace";

    private final HarnessSessionService harnessSessionService;
    private final AtomicInteger seq = new AtomicInteger();

    @Override
    public void reset(String sessionId) {
        if (!StringUtils.hasText(sessionId)) {
            return;
        }
        harnessSessionService.mergeSlots(sessionId, Map.of(SLOT_TRACE, new ArrayList<Map<String, Object>>()));
    }

    @Override
    public String openSpan(String sessionId, String kind, String label, String parentId, Map<String, Object> meta) {
        String id = nextId(kind);
        Map<String, Object> node = baseNode(id, kind, label, parentId, "running", null, meta);
        node.put("startedAt", Instant.now().toString());
        append(sessionId, node);
        WorkflowTraceContext.pushSpan(id);
        return id;
    }

    @Override
    public void closeSpan(String sessionId, String nodeId, String status, String summary, Map<String, Object> meta) {
        patch(sessionId, nodeId, status, summary, meta);
        WorkflowTraceContext.popSpan();
    }

    @Override
    public void record(String sessionId, String kind, String label, String status, String summary,
                       String parentId, Map<String, Object> meta) {
        String id = nextId(kind);
        Map<String, Object> node = baseNode(id, kind, label, parentId, status, summary, meta);
        node.put("startedAt", Instant.now().toString());
        node.put("endedAt", Instant.now().toString());
        append(sessionId, node);
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> trace(String sessionId) {
        Object raw = harnessSessionService.getSlots(sessionId).get(SLOT_TRACE);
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

    private void patch(String sessionId, String nodeId, String status, String summary, Map<String, Object> meta) {
        List<Map<String, Object>> nodes = new ArrayList<>(trace(sessionId));
        for (Map<String, Object> n : nodes) {
            if (nodeId.equals(n.get("id"))) {
                n.put("status", status);
                if (summary != null) {
                    n.put("summary", summary);
                }
                n.put("endedAt", Instant.now().toString());
                if (meta != null && !meta.isEmpty()) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> existing = (Map<String, Object>) n.get("meta");
                    Map<String, Object> merged = existing != null ? new LinkedHashMap<>(existing) : new LinkedHashMap<>();
                    merged.putAll(meta);
                    n.put("meta", merged);
                }
                Object started = n.get("startedAt");
                if (started instanceof String s) {
                    try {
                        long ms = Instant.parse(s).toEpochMilli();
                        n.put("durationMs", Math.max(0, Instant.now().toEpochMilli() - ms));
                    } catch (Exception ignored) {
                        /* ignore */
                    }
                }
                harnessSessionService.mergeSlots(sessionId, Map.of(SLOT_TRACE, nodes));
                return;
            }
        }
    }

    private void append(String sessionId, Map<String, Object> node) {
        if (!StringUtils.hasText(sessionId)) {
            return;
        }
        List<Map<String, Object>> nodes = new ArrayList<>(trace(sessionId));
        nodes.add(node);
        harnessSessionService.mergeSlots(sessionId, Map.of(SLOT_TRACE, nodes));
    }

    private static Map<String, Object> baseNode(String id, String kind, String label, String parentId, String status,
                                              String summary, Map<String, Object> meta) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("kind", kind);
        m.put("label", label);
        if (parentId != null) {
            m.put("parentId", parentId);
        }
        m.put("status", status);
        if (summary != null) {
            m.put("summary", summary);
        }
        if (meta != null && !meta.isEmpty()) {
            m.put("meta", new LinkedHashMap<>(meta));
        }
        return m;
    }

    private String nextId(String kind) {
        return (kind != null ? kind : "node") + "-" + seq.incrementAndGet();
    }
}