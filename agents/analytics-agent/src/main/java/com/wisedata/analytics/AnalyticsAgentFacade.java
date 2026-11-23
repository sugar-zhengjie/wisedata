package com.wisedata.analytics;

import com.wisedata.common.enums.AgentType;
import com.wisedata.core.analytics.AnalyticsQueryService;
import com.wisedata.core.semantic.UnityNl2SqlService;
import com.wisedata.core.analytics.dto.ChartSpec;
import com.wisedata.core.datasource.model.QueryResult;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.harness.facade.AgentFacade;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.llm.AgentLlmSupport;
import com.wisedata.harness.skill.ClarifySkill;
import com.wisedata.harness.session.HarnessSessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AnalyticsAgentFacade implements AgentFacade {

    private final ClarifySkill clarifySkill;
    private final AnalyticsQueryService analyticsQueryService;
    private final DatasetService datasetService;
    private final HarnessSessionService sessionService;
    private final AgentLlmSupport agentLlmSupport;
    private final UnityNl2SqlService unityNl2SqlService;

    @Override
    public AgentType agentType() {
        return AgentType.ANALYTICS;
    }

    @Override
    public AgentResponse handle(AgentRequest request) {
        String clarify = clarifySkill.buildClarifyHint(request.getUserMessage());
        Map<String, Object> nl2sql = unityNl2SqlService.translate(request.getUserMessage());
        Object datasetSlot = sessionService.getSlots(request.getSessionId()).get("activeDatasetId");
        Long datasetId = datasetSlot instanceof Number n ? n.longValue() : null;
        if (datasetId == null) {
            var datasets = datasetService.list();
            if (!datasets.isEmpty()) {
                datasetId = datasets.getFirst().getId();
            }
        }
        if (datasetId != null) {
            QueryResult preview = analyticsQueryService.previewDataset(datasetId, 50);
            ChartSpec chart = analyticsQueryService.buildChartFromQuery(preview, "数据预览");
            String llm = agentLlmSupport.tryLlmReply(request, "问数分析");
            String factual = clarify + "\n已对数据集 #" + datasetId + " 执行只读预览（最多50行）。";
            String reply = llm != null && !llm.isBlank() ? llm + "\n\n" + factual : factual;
            return AgentResponse.builder()
                    .replyText(reply)
                    .agentUsed(AgentType.ANALYTICS)
                    .events(List.of(
                            ConversationEvent.builder()
                                    .type("chart_spec")
                                    .payload(Map.of("chart", chart))
                                    .build(),
                            ConversationEvent.builder()
                                    .type("unity_nl2sql")
                                    .payload(nl2sql)
                                    .build()))
                    .build();
        }
        var metrics = analyticsQueryService.searchPublishedMetrics(request.getUserMessage());
        String llm = agentLlmSupport.tryLlmReply(request, "问数分析");
        String factual = clarify + "\n已发布指标匹配数: " + metrics.size();
        String reply = llm != null && !llm.isBlank() ? llm + "\n\n" + factual : factual;
        return AgentResponse.builder()
                .replyText(reply)
                .agentUsed(AgentType.ANALYTICS)
                .events(List.of(ConversationEvent.builder()
                        .type("unity_nl2sql")
                        .payload(nl2sql)
                        .build()))
                .build();
    }
}