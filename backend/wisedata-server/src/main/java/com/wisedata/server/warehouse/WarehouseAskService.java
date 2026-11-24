package com.wisedata.server.warehouse;

import com.wisedata.common.enums.AgentType;
import com.wisedata.core.analytics.AnalyticsQueryService;
import com.wisedata.core.config.AskReadyProperties;
import com.wisedata.core.warehouse.WarehouseReuseService;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.etl.flow.FlowDraftGenerator;
import com.wisedata.etl.flow.FlowService;
import com.wisedata.etl.flow.dto.FlowSaveRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.conversation.ConversationContextService;
import com.wisedata.harness.skill.ClarifySkill;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class WarehouseAskService {

    private final WarehouseReuseService warehouseReuseService;
    private final ClarifySkill clarifySkill;
    private final FlowDraftGenerator flowDraftGenerator;
    private final FlowService flowService;
    private final AnalyticsQueryService analyticsQueryService;
    private final AskReadyProperties askReadyProperties;
    private final ConversationContextService conversationContextService;

    public AgentResponse handle(String userMessage, String sessionId) {
        String ragQuery = conversationContextService.resolveRagQuery(sessionId, userMessage);
        WarehouseBuildPlan plan = warehouseReuseService.plan(userMessage, ragQuery);
        List<ConversationEvent> events = List.of(
                ConversationEvent.builder()
                        .type("warehouse_plan")
                        .payload(Map.of(
                                "action", plan.getAction(),
                                "startDatasetId", plan.getStartDatasetId(),
                                "startLayer", plan.getStartLayer(),
                                "confidence", plan.getConfidence(),
                                "missingLayers", plan.getMissingLayers(),
                                "evidence", plan.getEvidence()))
                        .build());
        if (plan.isNeedClarify()) {
            String hint = plan.getClarifyHint() != null ? plan.getClarifyHint() : clarifySkill.buildClarifyHint(userMessage);
            return AgentResponse.builder()
                    .replyText(hint)
                    .agentUsed(AgentType.ANALYTICS)
                    .events(List.of(
                            ConversationEvent.builder()
                                    .type("clarification_required")
                                    .payload(Map.of("hint", hint, "plan", plan))
                                    .build()))
                    .build();
        }
        if ("REUSE".equals(plan.getAction()) && plan.getStartDatasetId() != null) {
            var preview = analyticsQueryService.previewDataset(plan.getStartDatasetId(), 50);
            return AgentResponse.builder()
                    .replyText("复用已有 " + plan.getStartLayer() + " 数据集 #" + plan.getStartDatasetId()
                            + "，已预览最多 50 行。")
                    .agentUsed(AgentType.ANALYTICS)
                    .events(events)
                    .uiHints(Map.of("datasetId", plan.getStartDatasetId()))
                    .build();
        }
        if ("PARTIAL".equals(plan.getAction()) || "FULL".equals(plan.getAction())) {
            if (plan.getConfidence() < askReadyProperties.getMinConfidenceForExec() || plan.isNeedClarify()) {
                String hint = plan.getClarifyHint() != null ? plan.getClarifyHint()
                        : "置信度不足（" + plan.getConfidence() + "），请补充口径、时间范围与维度后再建仓。";
                return AgentResponse.builder()
                        .replyText(hint)
                        .agentUsed(AgentType.ANALYTICS)
                        .events(List.of(
                                events.getFirst(),
                                ConversationEvent.builder()
                                        .type("data_quality_low_confidence")
                                        .payload(Map.of("confidence", plan.getConfidence(), "hint", hint, "evidence", plan.getEvidence()))
                                        .build()))
                        .build();
            }
            FlowSaveRequest draft = flowDraftGenerator.fromPlan("问数建仓-" + sessionId, plan, userMessage);
            var flow = flowService.saveFlow(draft);
            return AgentResponse.builder()
                    .replyText("已生成 ETL 草案 #" + flow.getId() + "，请在流程页审改并提交审批后 FULL 运行。")
                    .agentUsed(AgentType.ETL)
                    .events(List.of(
                            events.getFirst(),
                            ConversationEvent.builder()
                                    .type("flow_draft_ready")
                                    .payload(Map.of("flowId", flow.getId(), "status", flow.getStatus()))
                                    .build()))
                    .uiHints(Map.of("link", "/etl/flows/" + flow.getId()))
                    .build();
        }
        return AgentResponse.builder()
                .replyText(clarifySkill.buildClarifyHint(userMessage))
                .agentUsed(AgentType.ORCHESTRATOR)
                .events(events)
                .build();
    }
}