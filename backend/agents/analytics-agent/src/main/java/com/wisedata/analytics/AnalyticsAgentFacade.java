package com.wisedata.analytics;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.agent.AgentCommand;
import com.wisedata.common.enums.AgentType;
import com.wisedata.core.config.AskReadyProperties;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.warehouse.PostAskWarehousePlanSupport;
import com.wisedata.core.warehouse.WarehouseBuildPlanService;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.harness.conversation.ConversationContextService;
import com.wisedata.harness.orchestration.WarehouseEtlCommandFactory;
import com.wisedata.core.analytics.AnalyticsExecutionService;
import com.wisedata.analytics.explore.AskExploreReactOrchestrator;
import com.wisedata.analytics.graph.AskWorkflowGraphFailureResponse;
import com.wisedata.analytics.graph.AskWorkflowGraphOrchestrator;
import com.wisedata.core.analytics.graph.AskWorkflowGraphProgressHolder;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.analytics.BiReportStore;
import com.wisedata.core.entity.BiReport;
import com.wisedata.core.analytics.VerifiedQueryService;
import com.wisedata.common.enums.AnalyticsDegradeCode;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.AskRunOptions;
import com.wisedata.harness.ask.AskWarehousePreferences;
import com.wisedata.harness.facade.AgentFacade;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.llm.AgentLlmSupport;
import com.wisedata.harness.session.FlowAnalyticsQuerySlots;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.common.workflow.WorkflowTraceContext;
import com.wisedata.harness.workflow.WorkflowRunCoordinator;
import com.wisedata.harness.workflow.WorkflowTraceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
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
    private final WorkflowTraceService workflowTraceService;
    private final WorkflowRunCoordinator workflowRunCoordinator;
    private final ObjectMapper objectMapper;
    private final WarehouseBuildPlanService warehouseBuildPlanService;
    private final AskReadyProperties askReadyProperties;
    private final ConversationContextService conversationContextService;
    private final AnalyticsProperties analyticsProperties;
    private final AskWorkflowGraphOrchestrator askWorkflowGraphOrchestrator;
    private final DatasetService datasetService;
    private final AskExploreReactOrchestrator askExploreReactOrchestrator;

    @Override
    public AgentType agentType() {
        return AgentType.ANALYTICS;
    }

    @Override
    public AgentResponse handle(AgentRequest request) {
        String userMessage = request.getUserMessage();
        String sessionId = request.getSessionId();
        log.info("analytics agent handle session={} msgLen={}",
                sessionId, userMessage == null ? 0 : userMessage.length());
        AnalyticsQuery previous = readPreviousForAsk(sessionId, userMessage);
        Map<String, Object> slots = sessionId != null ? sessionService.getSlots(sessionId) : Map.of();
        boolean ephemeral = sessionId != null
                && !AskWarehousePreferences.autoCreateWarehouse(slots);
        AskRunOptions runOpts = (ephemeral ? AskRunOptions.ephemeral() : AskRunOptions.none())
                .withSession(sessionId, slots);
        if (askExploreReactOrchestrator.isExploreMode(sessionId)) {
            log.info("analytics agent path=explore-react session={}", sessionId);
            return askExploreReactOrchestrator.invoke(request);
        }
        if (analyticsProperties.isAskWorkflowGraphEnabled()) {
            log.info("analytics agent path=graph session={}", sessionId);
            try {
                return askWorkflowGraphOrchestrator.invoke(
                        request, previous, runOpts, AskWorkflowGraphProgressHolder.current());
            } catch (Exception ex) {
                log.error("ask workflow graph failed session={}", sessionId, ex);
                return AskWorkflowGraphFailureResponse.from(ex);
            }
        }
        log.info("analytics agent path=legacy-ask session={}", sessionId);
        String nlSpan = workflowTraceService.openSpan(sessionId, "semantic_nl2sql", "Unity 语义 NL2SQL",
                WorkflowTraceContext.currentParentId(), Map.of("agent", "ANALYTICS"));
        AnalyticsExecution execution = analyticsExecutionService.ask(userMessage, previous, runOpts);
        log.info("analytics agent done session={} success={} clarify={} markVerified={} rows={}",
                sessionId, execution.isSuccess(), execution.isClarify(), execution.isMarkVerified(),
                execution.getRowCount());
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
                workflowRunCoordinator.markAwaitingClarify(sessionId);
            }
            List<ConversationEvent> events = new ArrayList<>();
            events.add(ConversationEvent.builder().type("clarification_required").payload(
                    com.wisedata.core.analytics.AskClarifyPayload.forEvent(
                            userFacing,
                            execution.getCandidates() == null ? List.of() : execution.getCandidates(),
                            execution)).build());
            appendDegradeEvent(events, execution);
            return reply(sessionId, userFacing, events);
        }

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
        } catch (RuntimeException ex) {
            log.warn("save analytics report failed: {}", ex.getMessage());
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
        return reply(sessionId, reply, events, warehouseCommands);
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

    private AgentResponse reply(String sessionId, String text, List<ConversationEvent> events) {
        return reply(sessionId, text, events, List.of());
    }

    private AgentResponse reply(String sessionId, String text, List<ConversationEvent> events,
                                List<AgentCommand> commands) {
        return AgentResponse.builder()
                .replyText(text)
                .agentUsed(AgentType.ANALYTICS)
                .events(events)
                .commands(commands == null ? List.of() : commands)
                .build();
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

    /** 澄清续答可沿用槽位 query；新发完整一问时不链上一轮 DSL，避免口径串台。 */
    private AnalyticsQuery readPreviousForAsk(String sessionId, String userMessage) {
        AnalyticsQuery previous = readQuery(sessionId);
        if (previous == null || userMessage == null) {
            return previous;
        }
        String priorQ = previous.getQuestion();
        if (priorQ == null || priorQ.isBlank()) {
            return previous;
        }
        if (priorQ.trim().equals(userMessage.trim())) {
            return previous;
        }
        return null;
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
