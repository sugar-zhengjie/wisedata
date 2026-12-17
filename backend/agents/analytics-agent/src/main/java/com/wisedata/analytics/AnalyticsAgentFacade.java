package com.wisedata.analytics;

import com.wisedata.common.enums.AgentType;
import com.wisedata.core.analytics.AnalyticsQueryService;
import com.wisedata.core.analytics.DatasetProfileService;
import com.wisedata.core.analytics.SemanticSqlService;
import com.wisedata.core.analytics.dto.ChartSpec;
import com.wisedata.core.datasource.model.QueryResult;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDatasetColumn;
import com.wisedata.harness.facade.AgentFacade;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.llm.AgentLlmSupport;
import com.wisedata.harness.skill.ClarifySkill;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.common.workflow.WorkflowTraceContext;
import com.wisedata.harness.workflow.WorkflowTimelineService;
import com.wisedata.harness.workflow.WorkflowTraceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AnalyticsAgentFacade implements AgentFacade {

    private final ClarifySkill clarifySkill;
    private final AnalyticsQueryService analyticsQueryService;
    private final DatasetProfileService datasetProfileService;
    private final SemanticSqlService semanticSqlService;
    private final DatasetService datasetService;
    private final HarnessSessionService sessionService;
    private final AgentLlmSupport agentLlmSupport;
    private final WorkflowTimelineService workflowTimelineService;
    private final WorkflowTraceService workflowTraceService;

    @Override
    public AgentType agentType() {
        return AgentType.ANALYTICS;
    }

    @Override
    public AgentResponse handle(AgentRequest request) {
        String userMessage = request.getUserMessage();
        String sessionId = request.getSessionId();
        ensureTimelineForDirectAnalytics(sessionId, userMessage);
        String clarify = clarifySkill.buildClarifyHint(userMessage);
        String nlSpan = workflowTraceService.openSpan(sessionId, "semantic_nl2sql", "Unity 语义 NL2SQL",
                WorkflowTraceContext.currentParentId(), Map.of("agent", "ANALYTICS"));
        Map<String, Object> nl2sql = semanticSqlService.translate(userMessage);
        String nlStatus = Boolean.TRUE.equals(nl2sql.get("success")) ? "success" : "failed";
        workflowTraceService.closeSpan(sessionId, nlSpan, nlStatus,
                String.valueOf(nl2sql.getOrDefault("metricName", nl2sql.getOrDefault("message", ""))),
                Map.of("usedSemanticLayer", nl2sql.get("usedSemanticLayer"),
                        "metricCode", nl2sql.get("metricCode")));
        String sqlSpan = workflowTraceService.openSpan(sessionId, "sql_execute", "只读 SQL 执行",
                WorkflowTraceContext.currentParentId(), Map.of());
        Map<String, Object> sqlRun = semanticSqlService.translateAndRun(userMessage, 200);
        String sqlStatus = Boolean.TRUE.equals(sqlRun.get("executed")) ? "success" : "failed";
        workflowTraceService.closeSpan(sessionId, sqlSpan, sqlStatus,
                Boolean.TRUE.equals(sqlRun.get("executed"))
                        ? sqlRun.get("rowCount") + " 行"
                        : String.valueOf(sqlRun.getOrDefault("executionError", sqlRun.get("message"))),
                Map.of("rowCount", sqlRun.get("rowCount")));

        Object datasetSlot = sessionService.getSlots(request.getSessionId()).get("activeDatasetId");
        Long datasetId = datasetSlot instanceof Number n ? n.longValue() : null;
        if (datasetId == null) {
            var datasets = datasetService.listWarehouseSemantic();
            if (!datasets.isEmpty()) {
                datasetId = datasets.getFirst().getId();
            }
        }

        List<ConversationEvent> events = new ArrayList<>();
        events.add(ConversationEvent.builder().type("unity_nl2sql").payload(nl2sql).build());

        StringBuilder factual = new StringBuilder(clarify);

        QueryResult dataForChart = null;
        if (Boolean.TRUE.equals(sqlRun.get("executed")) && sqlRun.get("result") instanceof QueryResult qr) {
            dataForChart = qr;
            events.add(ConversationEvent.builder()
                    .type("query_result")
                    .payload(Map.of("sql", nl2sql.get("sql"), "rowCount", sqlRun.get("rowCount")))
                    .build());
            factual.append("\n已执行 Unity 语义 SQL（只读），返回 ")
                    .append(sqlRun.get("rowCount")).append(" 行。");
        }

        if (datasetId != null) {
            datasetService.assertWarehouseSemanticDataset(datasetId);
            Map<String, Object> profile = datasetProfileService.describe(datasetId, 200);
            events.add(ConversationEvent.builder().type("dataset_profile").payload(profile).build());

            if (dataForChart == null) {
                dataForChart = analyticsQueryService.previewDataset(datasetId, 50);
            }

            if (wantsPivot(userMessage) && dataForChart.getColumns() != null && !dataForChart.getColumns().isEmpty()) {
                String dim = guessDimension(userMessage, datasetId);
                String measure = guessNumericMeasure(dataForChart, datasetId);
                if (dim != null) {
                    Map<String, Object> pivot = datasetProfileService.pivot(datasetId, dim, measure, 500);
                    events.add(ConversationEvent.builder().type("pivot_result").payload(pivot).build());
                    @SuppressWarnings("unchecked")
                    List<Map<String, Object>> pivotRows = (List<Map<String, Object>>) pivot.get("rows");
                    if (pivotRows != null && !pivotRows.isEmpty()) {
                        dataForChart = QueryResult.builder()
                                .columns(dataForChart.getColumns())
                                .rows(pivotRows)
                                .totalRows(pivotRows.size())
                                .build();
                        factual.append("\n已按「").append(dim).append("」做样本透视汇总。");
                    }
                }
            }

            ChartSpec chart = analyticsQueryService.buildChartFromQuery(
                    dataForChart,
                    Boolean.TRUE.equals(sqlRun.get("success")) ? "语义查询结果" : "数据预览",
                    userMessage);
            events.add(ConversationEvent.builder().type("chart_spec").payload(Map.of("chart", chart)).build());
            workflowTraceService.record(sessionId, "chart_build", "生成图表", "success",
                    chart.getChartType() + " · " + (chart.getData() != null ? chart.getData().size() : 0) + " 点",
                    WorkflowTraceContext.currentParentId(),
                    Map.of("chartType", chart.getChartType(), "datasetId", datasetId));
            markChartSuccess(sessionId, chart);
            factual.append("\n数据集 #").append(datasetId).append(" 画像与图表已生成。");
        } else {
            var metrics = analyticsQueryService.searchPublishedMetrics(userMessage);
            factual.append("\n已发布指标匹配数: ").append(metrics.size());
            if (sessionId != null && !sessionId.isBlank()) {
                workflowTimelineService.updateStep(sessionId, "analytics_chart", "success",
                        "续跑完成，没有可绘图的数据集", Map.of());
            }
        }

        String llm = agentLlmSupport.tryLlmReply(request, "问数分析");
        String reply = llm != null && !llm.isBlank() ? llm + "\n\n" + factual : factual.toString();

        return AgentResponse.builder()
                .replyText(reply)
                .agentUsed(AgentType.ANALYTICS)
                .events(events)
                .build();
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

    private void markChartSuccess(String sessionId, ChartSpec chart) {
        if (sessionId == null || sessionId.isBlank() || chart == null) {
            return;
        }
        String summary = chart.getTitle() != null ? chart.getTitle() : "查询结果";
        if (chart.getChartType() != null) {
            summary += " (" + chart.getChartType() + ")";
        }
        workflowTimelineService.updateStep(sessionId, "analytics_chart", "success", summary,
                Map.of("chartType", chart.getChartType() != null ? chart.getChartType() : "table"));
    }

    private boolean wantsPivot(String message) {
        if (message == null) {
            return false;
        }
        return message.contains("透视") || message.contains("汇总") || message.contains("分组")
                || message.contains("按") && message.contains("统计");
    }

    private String guessDimension(String message, Long datasetId) {
        List<DsDatasetColumn> cols = datasetService.listColumns(datasetId);
        for (DsDatasetColumn c : cols) {
            if (c.getColumnName() != null && message.contains(c.getColumnName())) {
                return c.getColumnName();
            }
        }
        return cols.isEmpty() ? null : cols.getFirst().getColumnName();
    }

    private String guessNumericMeasure(QueryResult sample, Long datasetId) {
        List<DsDatasetColumn> cols = datasetService.listColumns(datasetId);
        for (DsDatasetColumn c : cols) {
            String name = c.getColumnName();
            if (name != null && sample.getRows() != null && !sample.getRows().isEmpty()) {
                Object v = sample.getRows().getFirst().get(name);
                if (v instanceof Number) {
                    return name;
                }
            }
        }
        return null;
    }
}