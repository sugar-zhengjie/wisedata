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

    @Override
    public AgentType agentType() {
        return AgentType.ANALYTICS;
    }

    @Override
    public AgentResponse handle(AgentRequest request) {
        String userMessage = request.getUserMessage();
        String clarify = clarifySkill.buildClarifyHint(userMessage);
        Map<String, Object> nl2sql = semanticSqlService.translate(userMessage);
        Map<String, Object> sqlRun = semanticSqlService.translateAndRun(userMessage, 200);

        Object datasetSlot = sessionService.getSlots(request.getSessionId()).get("activeDatasetId");
        Long datasetId = datasetSlot instanceof Number n ? n.longValue() : null;
        if (datasetId == null) {
            var datasets = datasetService.list();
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
                    dataForChart, Boolean.TRUE.equals(sqlRun.get("success")) ? "语义查询结果" : "数据预览");
            events.add(ConversationEvent.builder().type("chart_spec").payload(Map.of("chart", chart)).build());
            factual.append("\n数据集 #").append(datasetId).append(" 画像与图表已生成。");
        } else {
            var metrics = analyticsQueryService.searchPublishedMetrics(userMessage);
            factual.append("\n已发布指标匹配数: ").append(metrics.size());
        }

        String llm = agentLlmSupport.tryLlmReply(request, "问数分析");
        String reply = llm != null && !llm.isBlank() ? llm + "\n\n" + factual : factual.toString();

        return AgentResponse.builder()
                .replyText(reply)
                .agentUsed(AgentType.ANALYTICS)
                .events(events)
                .build();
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