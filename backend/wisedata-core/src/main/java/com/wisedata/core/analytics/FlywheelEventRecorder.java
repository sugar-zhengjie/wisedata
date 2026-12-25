package com.wisedata.core.analytics;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.entity.AnalyticsAskEvent;
import com.wisedata.core.mapper.AnalyticsAskEventMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class FlywheelEventRecorder {

    public static final String TYPE_ASK = "ASK";
    public static final String TYPE_PLAN_ONLY = "PLAN_ONLY";
    public static final String TYPE_READINESS = "READINESS";
    public static final String TYPE_RESUME = "RESUME";
    public static final String TYPE_PLAN_STAGE = "PLAN_STAGE";
    public static final String TYPE_AGENT_CHAIN = "AGENT_CHAIN";
    public static final String TYPE_ETL_LIFECYCLE = "ETL_LIFECYCLE";
    public static final String TYPE_INGEST_LIFECYCLE = "INGEST_LIFECYCLE";
    public static final String TYPE_LOOP = "LOOP";
    public static final String TYPE_SEMANTIC_DRAFT = "SEMANTIC_DRAFT";

    private final AnalyticsAskEventMapper eventMapper;
    private final ObjectMapper objectMapper;

    public void recordAsk(String question, AnalyticsExecution execution, long durationMs, boolean executedSql) {
        record(TYPE_ASK, question, null, execution, durationMs, Map.of("executedSql", executedSql));
    }

    public void recordPlan(String question, AnalyticsExecution execution) {
        record(TYPE_PLAN_ONLY, question, null, execution, null, Map.of());
    }

    public void recordReadiness(String question, String sessionKey, String readinessOutcome, Long preferredDatasetId) {
        AnalyticsExecution stub = new AnalyticsExecution();
        stub.setSuccess("PROCEED".equals(readinessOutcome));
        stub.setClarify(!"PROCEED".equals(readinessOutcome));
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("readinessOutcome", readinessOutcome);
        if (preferredDatasetId != null) {
            meta.put("preferredDatasetId", preferredDatasetId);
        }
        record(TYPE_READINESS, question, sessionKey, stub, null, meta);
    }

    public void recordPlanStage(String question, String planStage, AnalyticsExecution execution) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("planStage", planStage);
        record(TYPE_PLAN_STAGE, question, null, execution, null, meta);
    }

    public void recordAgentChain(String sessionKey, String commandType, String targetAgent, boolean success, String detail) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("commandType", commandType);
        meta.put("targetAgent", targetAgent);
        meta.put("detail", detail);
        AnalyticsExecution stub = new AnalyticsExecution();
        stub.setSuccess(success);
        record(TYPE_AGENT_CHAIN, null, sessionKey, stub, null, meta);
    }

    public void recordEtlLifecycle(String sessionKey, String phase, boolean success, Map<String, Object> extra) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("phase", phase);
        if (extra != null) {
            meta.putAll(extra);
        }
        AnalyticsExecution stub = new AnalyticsExecution();
        stub.setSuccess(success);
        record(TYPE_ETL_LIFECYCLE, null, sessionKey, stub, null, meta);
    }

    public void recordIngestLifecycle(String sessionKey, String phase, Map<String, Object> extra) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("phase", phase);
        if (extra != null) {
            meta.putAll(extra);
        }
        AnalyticsExecution stub = new AnalyticsExecution();
        stub.setSuccess(true);
        record(TYPE_INGEST_LIFECYCLE, null, sessionKey, stub, null, meta);
    }

    public void recordLoop(String sessionKey, String loopMode, String waitEventType, String detail) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("loopMode", loopMode);
        meta.put("waitEventType", waitEventType);
        meta.put("detail", detail);
        AnalyticsExecution stub = new AnalyticsExecution();
        stub.setSuccess(!"exhausted".equals(loopMode));
        record(TYPE_LOOP, null, sessionKey, stub, null, meta);
    }

    public void recordSemanticDraft(String question, Map<String, Object> createdSummary) {
        AnalyticsExecution stub = new AnalyticsExecution();
        stub.setSuccess(true);
        record(TYPE_SEMANTIC_DRAFT, question, null, stub, null, createdSummary);
    }

    public void recordResume(String sessionKey, boolean success, String message, Long flowId) {
        AnalyticsExecution stub = new AnalyticsExecution();
        stub.setSuccess(success);
        stub.setMessage(message);
        Map<String, Object> meta = new LinkedHashMap<>();
        if (flowId != null) {
            meta.put("flowId", flowId);
        }
        record(TYPE_RESUME, null, sessionKey, stub, null, meta);
    }

    private void record(String eventType, String question, String sessionKey,
                        AnalyticsExecution execution, Long durationMs, Map<String, Object> extraMeta) {
        try {
            long projectId = ProjectContextHolder.requireProjectId();
            AnalyticsAskEvent event = new AnalyticsAskEvent();
            event.setProjectId(projectId);
            event.setEventType(eventType);
            event.setSessionKey(sessionKey);
            event.setRequestId(MDC.get("requestId"));
            event.setOutcome(resolveOutcome(execution));
            if (question != null) {
                event.setQuestionLen(question.length());
                event.setQuestionHash(sha256(question.trim()));
            }
            AnalyticsQuery q = execution == null ? null : execution.getQuery();
            if (q != null) {
                event.setMetricCode(q.getMetricCode());
                event.setDatasetId(q.getDatasetId());
                event.setDslJson(writeJson(q));
            }
            if (execution != null) {
                event.setDegradeCode(execution.getDegradeCode() == null ? null : execution.getDegradeCode().name());
                event.setRowCount(execution.getRowCount());
                if (execution.isMarkVerified()) {
                    event.setVerifiedMatch("MARK");
                } else if (execution.getProvenance() != null && execution.getProvenance().getVerifiedMatch() != null) {
                    event.setVerifiedMatch(execution.getProvenance().getVerifiedMatch());
                }
                if (execution.getProvenance() != null) {
                    event.setProvenanceJson(writeJson(execution.getProvenance()));
                }
            }
            event.setDurationMs(durationMs);
            Map<String, Object> meta = extraMeta == null ? new LinkedHashMap<>() : new LinkedHashMap<>(extraMeta);
            if (question != null && question.length() > 0) {
                meta.put("question", question.length() > 512 ? question.substring(0, 512) : question);
            }
            if (!meta.isEmpty()) {
                event.setMetaJson(writeJson(meta));
            }
            event.setCreatedAt(LocalDateTime.now());
            eventMapper.insert(event);
        } catch (Exception ex) {
            log.debug("flywheel event skip: {}", ex.getMessage());
        }
    }

    private static String resolveOutcome(AnalyticsExecution execution) {
        if (execution == null) {
            return "FAIL";
        }
        if (execution.isClarify()) {
            return "CLARIFY";
        }
        if (execution.isSuccess()) {
            if (execution.getDegradeCode() != null && !"NONE".equals(execution.getDegradeCode().name())) {
                return "DEGRADE";
            }
            return "SUCCESS";
        }
        return "FAIL";
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return null;
        }
    }

    static String sha256(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            return null;
        }
    }
}