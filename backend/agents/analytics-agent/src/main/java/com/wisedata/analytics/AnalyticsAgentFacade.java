package com.wisedata.analytics;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.enums.AgentType;
import com.wisedata.core.analytics.AnalyticsExecutionService;
import com.wisedata.core.analytics.BiReportStore;
import com.wisedata.core.analytics.VerifiedQueryService;
import com.wisedata.core.analytics.dto.AnalyticsDegradeCode;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.harness.facade.AgentFacade;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.llm.AgentLlmSupport;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.common.workflow.WorkflowTraceContext;
import com.wisedata.harness.workflow.WorkflowTimelineService;
import com.wisedata.harness.workflow.WorkflowTraceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class AnalyticsAgentFacade implements AgentFacade {

    private static final String QUERY_SLOT = "analyticsQuery";

    private final AnalyticsExecutionService analyticsExecutionService;
    private final VerifiedQueryService verifiedQueryService;
    private final BiReportStore biReportStore;
    private final HarnessSessionService sessionService;
    private final AgentLlmSupport agentLlmSupport;
    private final WorkflowTimelineService workflowTimelineService;
    private final WorkflowTraceService workflowTraceService;
    private final ObjectMapper objectMapper;

    @Override
    public AgentType agentType() {
        return AgentType.ANALYTICS;
    }

    @Override
    public AgentResponse handle(AgentRequest request) {
        String userMessage = request.getUserMessage();
        String sessionId = request.getSessionId();
        ensureTimelineForDirectAnalytics(sessionId, userMessage);
        AnalyticsQuery previous = readQuery(sessionId);
        String nlSpan = workflowTraceService.openSpan(sessionId, "semantic_nl2sql", "Unity 语义 NL2SQL",
                WorkflowTraceContext.currentParentId(), Map.of("agent", "ANALYTICS"));
        AnalyticsExecution execution = analyticsExecutionService.ask(userMessage, previous);
        String nlStatus = execution.isSuccess() ? "success" : (execution.isClarify() || execution.isMarkVerified() ? "success" : "failed");
        workflowTraceService.closeSpan(sessionId, nlSpan, nlStatus,
                execution.getQuery() != null ? String.valueOf(execution.getQuery().getMetricName()) : execution.getMessage(),
                Map.of("clarify", execution.isClarify()));

        if (execution.isMarkVerified() && execution.getQuery() != null) {
            String savedQuestion = execution.getQuery().getQuestion() != null ? execution.getQuery().getQuestion() : userMessage;
            verifiedQueryService.save(savedQuestion, execution.getQuery());
            return reply(sessionId, "已记录为正确问法，下次会优先按这次的指标、维度和过滤来查。", List.of(
                    ConversationEvent.builder().type("verified_query").payload(Map.of("question", savedQuestion)).build()));
        }
        if (execution.isClarify() || !execution.isSuccess()) {
            String userFacing = execution.getUserMessage() != null ? execution.getUserMessage()
                    : (execution.getMessage() == null ? "需要补充问题" : execution.getMessage());
            if (sessionId != null && !sessionId.isBlank()) {
                workflowTimelineService.updateStep(sessionId, "analytics_chart", "failed", userFacing, Map.of());
            }
            List<ConversationEvent> events = new ArrayList<>();
            events.add(ConversationEvent.builder().type("clarification_required").payload(Map.of(
                    "message", userFacing,
                    "candidates", execution.getCandidates() == null ? List.of() : execution.getCandidates()
            )).build());
            appendDegradeEvent(events, execution);
            return reply(sessionId, userFacing, events);
        }

        if (sessionId != null && !sessionId.isBlank()) {
            sessionService.mergeSlots(sessionId, Map.of(QUERY_SLOT, objectMapper.convertValue(execution.getQuery(), Map.class)));
        }
        String sqlSpan = workflowTraceService.openSpan(sessionId, "sql_execute", "只读 SQL 执行",
                WorkflowTraceContext.currentParentId(), Map.of());
        workflowTraceService.closeSpan(sessionId, sqlSpan, "success", execution.getRowCount() + " 行",
                Map.of("rowCount", execution.getRowCount()));

        List<ConversationEvent> events = new ArrayList<>();
        events.add(ConversationEvent.builder().type("unity_nl2sql").payload(Map.of(
                "success", true,
                "sql", execution.getSql() == null ? "" : execution.getSql(),
                "metricCode", execution.getQuery().getMetricCode(),
                "metricName", execution.getQuery().getMetricName() == null ? "" : execution.getQuery().getMetricName()
        )).build());
        events.add(ConversationEvent.builder().type("query_result").payload(Map.of(
                "sql", execution.getSql() == null ? "" : execution.getSql(),
                "rowCount", execution.getRowCount()
        )).build());
        events.add(ConversationEvent.builder().type("chart_spec").payload(Map.of(
                "chart", execution.getChart(),
                "query", execution.getQuery()
        )).build());
        events.add(ConversationEvent.builder().type("insight").payload(execution.getInsight()).build());
        appendDegradeEvent(events, execution);
        workflowTraceService.record(sessionId, "chart_build", "生成图表", "success",
                execution.getChart().getChartType() + " · " + execution.getRowCount() + " 点",
                WorkflowTraceContext.currentParentId(),
                Map.of("chartType", execution.getChart().getChartType()));
        markChartSuccess(sessionId, execution.getChart().getTitle(), execution.getChart().getChartType());
        try {
            biReportStore.upsert(sessionId, execution);
        } catch (RuntimeException ex) {
            log.warn("save analytics report failed: {}", ex.getMessage());
        }

        String facts = execution.getNarrative() == null ? "" : execution.getNarrative();
        AgentRequest grounded = request.toBuilder()
                .userMessage("只根据下面的事实写一段中文解读，不要发明事实里没有的数字。\n" + facts + "\n用户问题：" + userMessage)
                .build();
        String llm = agentLlmSupport.tryLlmReply(grounded, "问数分析");
        String reply = llm != null && !llm.isBlank() ? llm : facts;
        return reply(sessionId, reply, events);
    }

    private AgentResponse reply(String sessionId, String text, List<ConversationEvent> events) {
        return AgentResponse.builder()
                .replyText(text)
                .agentUsed(AgentType.ANALYTICS)
                .events(events)
                .build();
    }

    private AnalyticsQuery readQuery(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        Object raw = sessionService.findSlotsOrEmpty(sessionId).get(QUERY_SLOT);
        if (raw == null) {
            return null;
        }
        try {
            return objectMapper.convertValue(raw, AnalyticsQuery.class);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private void ensureTimelineForDirectAnalytics(String sessionId, String userMessage) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        if (!workflowTimelineService.timeline(sessionId).isEmpty()) {
            return;
        }
        workflowTimelineService.beginRun(sessionId, userMessage);
        workflowTimelineService.updateStep(sessionId, "readiness", "skipped", "直连问数 Agent", Map.of());
        workflowTimelineService.updateStep(sessionId, "plan", "skipped", null, Map.of());
        workflowTimelineService.updateStep(sessionId, "clarify", "skipped", null, Map.of());
        workflowTimelineService.updateStep(sessionId, "etl_draft", "skipped", null, Map.of());
        workflowTimelineService.updateStep(sessionId, "approval", "skipped", null, Map.of());
        workflowTimelineService.updateStep(sessionId, "etl_run", "skipped", null, Map.of());
        workflowTimelineService.updateStep(sessionId, "analytics_chart", "running", "生成图表…", Map.of());
    }

    private static void appendDegradeEvent(List<ConversationEvent> events, AnalyticsExecution execution) {
        if (execution.getDegradeCode() == null || execution.getDegradeCode() == AnalyticsDegradeCode.NONE) {
            return;
        }
        if (execution.getUserMessage() == null || execution.getUserMessage().isBlank()) {
            return;
        }
        events.add(ConversationEvent.builder().type("analytics_degrade").payload(Map.of(
                "degradeCode", execution.getDegradeCode().name(),
                "userMessage", execution.getUserMessage()
        )).build());
    }

    private void markChartSuccess(String sessionId, String title, String chartType) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        String summary = title != null ? title : "查询结果";
        if (chartType != null) {
            summary += " (" + chartType + ")";
        }
        workflowTimelineService.updateStep(sessionId, "analytics_chart", "success", summary,
                Map.of("chartType", chartType != null ? chartType : "table"));
    }
}
