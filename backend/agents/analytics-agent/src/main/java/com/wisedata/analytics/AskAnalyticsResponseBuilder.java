package com.wisedata.analytics;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.agent.AgentCommand;
import com.wisedata.common.enums.AgentType;
import com.wisedata.common.enums.AnalyticsDegradeCode;
import com.wisedata.core.analytics.AskResultSanityChecker;
import com.wisedata.core.analytics.BiReportStore;
import com.wisedata.core.analytics.FlywheelPlanStage;
import com.wisedata.core.analytics.FlywheelEventRecorder;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.analytics.VerifiedQueryService;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.analytics.graph.AskWorkflowHarnessContext;
import com.wisedata.core.analytics.graph.AskGraphStreamEvent;
import com.wisedata.core.config.AskReadyProperties;
import com.wisedata.core.entity.BiReport;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.warehouse.PostAskWarehousePlanSupport;
import com.wisedata.core.warehouse.WarehouseBuildPlanService;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.harness.ask.AskWarehousePreferences;
import com.wisedata.harness.conversation.ConversationContextService;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.llm.AgentLlmSupport;
import com.wisedata.harness.orchestration.HarnessDispatchCorrelation;
import com.wisedata.harness.orchestration.WarehouseEtlCommandFactory;
import com.wisedata.harness.session.FlowAnalyticsQuerySlots;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.common.workflow.WorkflowTraceContext;
import com.wisedata.harness.workflow.WorkflowRunCoordinator;
import com.wisedata.harness.workflow.WorkflowTraceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class AskAnalyticsResponseBuilder {

    private static final String QUERY_SLOT = "analyticsQuery";

    private final VerifiedQueryService verifiedQueryService;
    private final BiReportStore biReportStore;
    private final HarnessSessionService sessionService;
    private final AgentLlmSupport agentLlmSupport;
    private final WorkflowTraceService workflowTraceService;
    private final WorkflowRunCoordinator workflowRunCoordinator;
    private final ObjectMapper objectMapper;
    private final WarehouseBuildPlanService warehouseBuildPlanService;
    private final AskReadyProperties askReadyProperties;
    private final ConversationContextService conversationContextService;
    private final DatasetService datasetService;
    private final AskResultSanityChecker askResultSanityChecker;
    private final FlywheelEventRecorder flywheelEventRecorder;
    private final AnalyticsProperties analyticsProperties;

    public AgentResponse fromExecution(AgentRequest request, AnalyticsExecution execution,
                                       List<AskGraphStreamEvent> graphNodes) {
        String userMessage = request.getUserMessage();
        String sessionId = request.getSessionId();
        String nlSpan = workflowTraceService.openSpan(sessionId, "semantic_nl2sql", "Unity 语义 NL2SQL",
                WorkflowTraceContext.currentParentId(), Map.of("agent", "ANALYTICS", "graph", true));
        String nlStatus = execution.isSuccess() ? "success" : (execution.isClarify() || execution.isMarkVerified() ? "success" : "failed");
        workflowTraceService.closeSpan(sessionId, nlSpan, nlStatus,
                execution.getQuery() != null ? String.valueOf(execution.getQuery().getMetricName()) : execution.getMessage(),
                Map.of("clarify", execution.isClarify()));

        if (execution.isMarkVerified() && execution.getQuery() != null) {
            String savedQuestion = execution.getQuery().getQuestion() != null ? execution.getQuery().getQuestion() : userMessage;
            verifiedQueryService.save(savedQuestion, execution.getQuery());
            return reply(sessionId, "已记录为正确问法，下次会优先按这次的指标、维度和过滤来查。", List.of(
                    ConversationEvent.builder().type("verified_query").payload(Map.of("question", savedQuestion)).build()),
                    graphNodes);
        }
        if (execution.isClarify() || !execution.isSuccess()) {
            String userFacing = execution.getUserMessage() != null ? execution.getUserMessage()
                    : (execution.getMessage() == null ? "需要补充问题" : execution.getMessage());
            if (sessionId != null && !sessionId.isBlank()) {
                workflowRunCoordinator.markAwaitingClarify(sessionId);
            }
            List<ConversationEvent> events = new ArrayList<>();
            events.add(ConversationEvent.builder().type("clarification_required").payload(
                    com.wisedata.core.analytics.AskClarifyPayload.forEvent(
                            userFacing,
                            execution.getCandidates() == null ? List.of() : execution.getCandidates(),
                            execution)).build());
            appendDegradeEvent(events, execution);
            return reply(sessionId, userFacing, events, graphNodes);
        }

        Map<String, Object> slots = sessionId != null ? sessionService.getSlots(sessionId) : Map.of();
        boolean ephemeral = sessionId != null && !AskWarehousePreferences.autoCreateWarehouse(slots);
        if (sessionId != null && !sessionId.isBlank()) {
            Map<String, Object> queryMap = objectMapper.convertValue(execution.getQuery(), Map.class);
            Map<String, Object> slotUpdates = new LinkedHashMap<>();
            slotUpdates.put(QUERY_SLOT, queryMap);
            slotUpdates.put(WorkflowRunCoordinator.SLOT_ASK_REQUIRES_WAREHOUSE, execution.isRequiresWarehouse());
            if (execution.getFeasibilityOutcome() != null) {
                slotUpdates.put(WorkflowRunCoordinator.SLOT_ASK_FEASIBILITY_OUTCOME, execution.getFeasibilityOutcome());
            }
            sessionService.mergeSlots(sessionId, slotUpdates);
            Long bindFlowId = flowIdForQueryBind(sessionId);
            if (bindFlowId != null) {
                FlowAnalyticsQuerySlots.bindQuery(sessionService, sessionId, bindFlowId, queryMap);
            }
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
        events.add(ConversationEvent.builder().type("ask_trust").payload(buildAskTrustPayload(execution)).build());
        Map<String, Object> chartPayload = new LinkedHashMap<>();
        chartPayload.put("chart", execution.getChart());
        chartPayload.put("query", execution.getQuery());
        events.add(ConversationEvent.builder().type("insight").payload(execution.getInsight()).build());
        appendDegradeEvent(events, execution);
        workflowTraceService.record(sessionId, "chart_build", "生成图表", "success",
                execution.getChart().getChartType() + " · " + execution.getRowCount() + " 点",
                WorkflowTraceContext.currentParentId(),
                Map.of("chartType", execution.getChart().getChartType()));
        Map<String, Object> runSlots = sessionService.getSlots(sessionId);
        Long workflowRunId = WorkflowRunCoordinator.parseWorkflowRunId(runSlots);
        Integer userTurnIndex = WorkflowRunCoordinator.parseLiveUserTurnIndex(runSlots);
        BiReport savedReport = null;
        try {
            savedReport = biReportStore.upsert(sessionId, workflowRunId, userTurnIndex, execution);
        } catch (RuntimeException ignored) {
            // best-effort persist
        }
        if (savedReport != null) {
            chartPayload.put("reportId", savedReport.getId());
        }
        if (workflowRunId != null) {
            chartPayload.put("workflowRunId", workflowRunId);
        }
        events.add(ConversationEvent.builder().type("chart_spec").payload(chartPayload).build());
        workflowRunCoordinator.clearAwaitingClarify(sessionId);

        String facts = execution.getNarrative() == null ? "" : execution.getNarrative();
        String tableFacts = chartRowsForLlm(execution);
        String groundedFacts = facts + tableFacts;
        AgentRequest grounded = request.toBuilder()
                .userMessage("只根据下面的事实写一段中文解读，不要发明事实里没有的数字；若事实中含多列指标（如平均年龄、平均 BMI），必须在解读中体现。\n"
                        + groundedFacts + "\n用户问题：" + userMessage)
                .build();
        String llm = agentLlmSupport.tryLlmReply(grounded, "问数分析");
        String reply = llm != null && !llm.isBlank() ? llm : facts;
        String catalogNote = semanticCatalogNote(execution.getUserMessage());
        if (catalogNote != null) {
            reply = reply + "\n\n" + catalogNote;
        }
        List<AgentCommand> warehouseCommands = buildWarehouseEtlCommands(
                execution, userMessage, sessionId, slots, ephemeral);
        if (!warehouseCommands.isEmpty()) {
            events.add(WarehouseEtlCommandFactory.warehouseEtlEvent(warehouseCommands));
        }
        return reply(sessionId, reply, events, warehouseCommands, graphNodes);
    }

    private AgentResponse reply(String sessionId, String text, List<ConversationEvent> events,
                                List<AskGraphStreamEvent> graphNodes) {
        return reply(sessionId, text, events, List.of(), graphNodes);
    }

    private AgentResponse reply(String sessionId, String text, List<ConversationEvent> events,
                                List<AgentCommand> commands, List<AskGraphStreamEvent> graphNodes) {
        List<ConversationEvent> all = new ArrayList<>(events == null ? List.of() : events);
        if (graphNodes != null) {
            Object correlation = sessionId != null
                    ? sessionService.getSlots(sessionId).get(HarnessDispatchCorrelation.SLOT_DISPATCH_CORRELATION_ID)
                    : null;
            for (AskGraphStreamEvent node : graphNodes) {
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("nodeId", node.nodeId());
                payload.put("phase", node.phase());
                payload.put("clarify", node.clarify());
                payload.put("durationMs", node.durationMs());
                if (correlation != null) {
                    payload.put("correlationId", correlation);
                }
                all.add(ConversationEvent.builder().type("graph_node").payload(payload).build());
            }
        }
        return AgentResponse.builder()
                .replyText(text)
                .agentUsed(AgentType.ANALYTICS)
                .events(all)
                .commands(commands == null ? List.of() : commands)
                .build();
    }

    private List<AgentCommand> buildWarehouseEtlCommands(AnalyticsExecution execution, String userMessage,
                                                           String sessionId, Map<String, Object> slots,
                                                           boolean ephemeral) {
        if (ephemeral || execution == null || !execution.isSuccess()) {
            return List.of();
        }
        if (!AskWarehousePreferences.autoCreateWarehouse(slots)) {
            return List.of();
        }
        boolean pipelineAfterAsk = askReadyProperties.isAutoWarehousePipelineAfterAsk();
        if (askReadyProperties.isRequiresWarehouseFromPipelineOnly()
                && !execution.isRequiresWarehouse()
                && !pipelineAfterAsk) {
            return List.of();
        }
        String ragQuery = conversationContextService.resolveRagQuery(sessionId, userMessage);
        WarehouseBuildPlan plan = warehouseBuildPlanService.planForQuestion(userMessage, ragQuery);
        if (plan == null || plan.isNeedClarify()) {
            return List.of();
        }
        if (plan.getConfidence() < askReadyProperties.getMinConfidenceForExec()) {
            return List.of();
        }
        Long datasetId = execution.getQuery() != null ? execution.getQuery().getDatasetId() : null;
        DsDataset queryDs = loadQueryDataset(datasetId);
        if (!PostAskWarehousePlanSupport.prepareForHarnessMaterialize(plan, execution, queryDs)) {
            return List.of();
        }
        return WarehouseEtlCommandFactory.materializeDraft(plan, userMessage, datasetId);
    }

    private DsDataset loadQueryDataset(Long datasetId) {
        if (datasetId == null) {
            return null;
        }
        try {
            return datasetService.getById(datasetId);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static String chartRowsForLlm(AnalyticsExecution execution) {
        if (execution.getChart() == null || execution.getChart().getData() == null
                || execution.getChart().getData().isEmpty()) {
            return "";
        }
        List<Map<String, Object>> rows = execution.getChart().getData();
        int limit = Math.min(rows.size(), 12);
        StringBuilder sb = new StringBuilder("\n\n查询结果表（共 ").append(execution.getRowCount()).append(" 行，列含 ");
        sb.append(String.join("、", rows.getFirst().keySet()));
        sb.append("，示例 ").append(limit).append(" 行）：\n");
        for (int i = 0; i < limit; i++) {
            sb.append(rows.get(i)).append('\n');
        }
        return sb.toString();
    }

    private static String semanticCatalogNote(String userMessage) {
        if (userMessage == null) {
            return null;
        }
        int idx = userMessage.indexOf("语义层：");
        if (idx < 0) {
            return null;
        }
        return userMessage.substring(idx).trim();
    }

    private Long flowIdForQueryBind(String sessionId) {
        Map<String, Object> slots = sessionService.findSlotsOrEmpty(sessionId);
        Object awaiting = slots.get("plannerAwaitingEtl");
        if (Boolean.TRUE.equals(awaiting) || "true".equalsIgnoreCase(String.valueOf(awaiting))) {
            return longVal(slots.get("plannerFlowId"));
        }
        return longVal(slots.get("activeFlowId"));
    }

    private static Long longVal(Object o) {
        if (o instanceof Number n) {
            return n.longValue();
        }
        if (o != null) {
            try {
                return Long.parseLong(o.toString());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private Map<String, Object> buildAskTrustPayload(AnalyticsExecution execution) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("provenance", execution.getProvenance());
        payload.put("sql", execution.getSql() == null ? "" : execution.getSql());
        payload.put("compareSql", execution.getCompareSql() == null ? "" : execution.getCompareSql());
        payload.put("degradeCode", execution.getDegradeCode() == null
                ? AnalyticsDegradeCode.NONE.name()
                : execution.getDegradeCode().name());
        payload.put("userMessage", execution.getUserMessage() == null ? "" : execution.getUserMessage());
        payload.put("mandatoryFilterApplied", execution.isMandatoryFilterApplied());
        payload.put("rowPoliciesApplied", execution.isRowPoliciesApplied());
        if (execution.getQuery() != null) {
            payload.put("metricCode", execution.getQuery().getMetricCode());
            payload.put("metricName", execution.getQuery().getMetricName());
        }
        if (execution.getDataSourceKind() != null) {
            payload.put("dataSourceKind", execution.getDataSourceKind().name());
        }
        return payload;
    }

    public void graphMergeQuerySlots(AgentRequest request, AnalyticsExecution execution, AskWorkflowHarnessContext harness) {
        String sessionId = request.getSessionId();
        Map<String, Object> slots = sessionId != null ? sessionService.getSlots(sessionId) : Map.of();
        harness.setEphemeralAsk(sessionId != null && !AskWarehousePreferences.autoCreateWarehouse(slots));
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        Map<String, Object> queryMap = objectMapper.convertValue(execution.getQuery(), Map.class);
        Map<String, Object> slotUpdates = new LinkedHashMap<>();
        slotUpdates.put(QUERY_SLOT, queryMap);
        slotUpdates.put(WorkflowRunCoordinator.SLOT_ASK_REQUIRES_WAREHOUSE, execution.isRequiresWarehouse());
        if (execution.getFeasibilityOutcome() != null) {
            slotUpdates.put(WorkflowRunCoordinator.SLOT_ASK_FEASIBILITY_OUTCOME, execution.getFeasibilityOutcome());
        }
        sessionService.mergeSlots(sessionId, slotUpdates);
        Long bindFlowId = flowIdForQueryBind(sessionId);
        if (bindFlowId != null) {
            FlowAnalyticsQuerySlots.bindQuery(sessionService, sessionId, bindFlowId, queryMap);
        }
    }

    public void graphBuildConversationEvents(AgentRequest request, AnalyticsExecution execution,
                                             AskWorkflowHarnessContext harness) {
        String sessionId = request.getSessionId();
        String nlSpan = workflowTraceService.openSpan(sessionId, "semantic_nl2sql", "Unity 语义 NL2SQL",
                WorkflowTraceContext.currentParentId(), Map.of("agent", "ANALYTICS", "graph", true));
        workflowTraceService.closeSpan(sessionId, nlSpan, "success",
                execution.getQuery() != null ? String.valueOf(execution.getQuery().getMetricName()) : "",
                Map.of("clarify", false));
        String sqlSpan = workflowTraceService.openSpan(sessionId, "sql_execute", "只读 SQL 执行",
                WorkflowTraceContext.currentParentId(), Map.of());
        workflowTraceService.closeSpan(sessionId, sqlSpan, "success", execution.getRowCount() + " 行",
                Map.of("rowCount", execution.getRowCount()));

        List<ConversationEvent> events = harness.getEvents();
        String metricCode = execution.getQuery() != null ? execution.getQuery().getMetricCode() : "";
        String metricName = execution.getQuery() != null && execution.getQuery().getMetricName() != null
                ? execution.getQuery().getMetricName() : "";
        events.add(ConversationEvent.builder().type("unity_nl2sql").payload(Map.of(
                "success", true,
                "sql", execution.getSql() == null ? "" : execution.getSql(),
                "metricCode", metricCode,
                "metricName", metricName
        )).build());
        events.add(ConversationEvent.builder().type("query_result").payload(Map.of(
                "sql", execution.getSql() == null ? "" : execution.getSql(),
                "rowCount", execution.getRowCount()
        )).build());
        events.add(ConversationEvent.builder().type("ask_trust").payload(buildAskTrustPayload(execution)).build());
        Map<String, Object> chartPayload = new LinkedHashMap<>();
        chartPayload.put("chart", execution.getChart());
        chartPayload.put("query", execution.getQuery());
        events.add(ConversationEvent.builder().type("insight").payload(execution.getInsight()).build());
        appendDegradeEvent(events, execution);
        askResultSanityChecker.check(execution).ifPresent(finding -> {
            events.add(ConversationEvent.builder()
                    .type("result_suspicious")
                    .payload(finding.toPayload())
                    .build());
            flywheelEventRecorder.recordPlanStage(
                    execution.getQuery() != null ? execution.getQuery().getQuestion() : request.getUserMessage(),
                    FlywheelPlanStage.RESULT_SUSPICIOUS,
                    execution);
        });
        if (execution.getChart() != null) {
            workflowTraceService.record(sessionId, "chart_build", "生成图表", "success",
                    execution.getChart().getChartType() + " · " + execution.getRowCount() + " 点",
                    WorkflowTraceContext.currentParentId(),
                    Map.of("chartType", execution.getChart().getChartType()));
        }
        harness.getChartDraft().setChartPayload(chartPayload);
    }

    public void graphPersistBiReport(AgentRequest request, AnalyticsExecution execution,
                                     AskWorkflowHarnessContext harness) {
        String sessionId = request.getSessionId();
        Map<String, Object> chartPayload = harness.getChartDraft().getChartPayload();
        if (chartPayload == null) {
            return;
        }
        Map<String, Object> runSlots = sessionService.getSlots(sessionId);
        Long workflowRunId = WorkflowRunCoordinator.parseWorkflowRunId(runSlots);
        Integer userTurnIndex = WorkflowRunCoordinator.parseLiveUserTurnIndex(runSlots);
        BiReport savedReport = null;
        try {
            savedReport = biReportStore.upsert(sessionId, workflowRunId, userTurnIndex, execution);
        } catch (RuntimeException ignored) {
            // best-effort
        }
        if (savedReport != null) {
            chartPayload.put("reportId", savedReport.getId());
        }
        if (workflowRunId != null) {
            chartPayload.put("workflowRunId", workflowRunId);
        }
        harness.getEvents().add(ConversationEvent.builder().type("chart_spec").payload(chartPayload).build());
        workflowRunCoordinator.clearAwaitingClarify(sessionId);
    }

    public void graphNarrativeLlm(AgentRequest request, AnalyticsExecution execution,
                                  AskWorkflowHarnessContext harness) {
        String userMessage = request.getUserMessage();
        String facts = execution.getNarrative() == null ? "" : execution.getNarrative();
        String groundedFacts = facts + chartRowsForLlm(execution);
        AgentRequest grounded = request.toBuilder()
                .userMessage("只根据下面的事实写一段中文解读，不要发明事实里没有的数字；若事实中含多列指标（如平均年龄、平均 BMI），必须在解读中体现。\n"
                        + groundedFacts + "\n用户问题：" + userMessage)
                .build();
        String llm = agentLlmSupport.tryLlmReply(grounded, "问数分析");
        String reply = llm != null && !llm.isBlank() ? llm : facts;
        String catalogNote = semanticCatalogNote(execution.getUserMessage());
        if (catalogNote != null) {
            reply = reply + "\n\n" + catalogNote;
        }
        harness.setReplyText(reply);
    }

    public void graphWarehouseCommands(AgentRequest request, AnalyticsExecution execution,
                                       AskWorkflowHarnessContext harness) {
        String sessionId = request.getSessionId();
        Map<String, Object> slots = sessionId != null ? sessionService.getSlots(sessionId) : Map.of();
        List<AgentCommand> warehouseCommands = buildWarehouseEtlCommands(
                execution, request.getUserMessage(), sessionId, slots, harness.isEphemeralAsk());
        harness.getCommands().addAll(warehouseCommands);
        if (!warehouseCommands.isEmpty()) {
            harness.getEvents().add(WarehouseEtlCommandFactory.warehouseEtlEvent(warehouseCommands));
        }
    }

    public AgentResponse graphFinalizeAgentResponse(AgentRequest request, AnalyticsExecution execution,
                                                    AskWorkflowHarnessContext harness,
                                                    List<AskGraphStreamEvent> graphNodes) {
        return reply(request.getSessionId(), harness.getReplyText(), harness.getEvents(), harness.getCommands(), graphNodes);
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
}