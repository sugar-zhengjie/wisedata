package com.wisedata.etl.facade;

import com.wisedata.common.enums.AgentType;
import com.wisedata.common.enums.EtlFlowStatus;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.entity.EtlFlow;
import com.wisedata.etl.flow.FlowService;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.orchestration.AnalyticsIntentMatcher;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.session.SessionFlowSlots;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
public class HarnessEtlSubmitHandler {

    private static final Pattern FLOW_HASH = Pattern.compile("#(\\d+)");

    private final FlowService flowService;
    private final HarnessSessionService sessionService;
    private final AnalyticsIntentMatcher analyticsIntentMatcher;

    public Optional<AgentResponse> tryHandle(AgentRequest request) {
        String message = request.getUserMessage();
        if (!StringUtils.hasText(message) || !analyticsIntentMatcher.looksLikeEtlSubmit(message)) {
            return Optional.empty();
        }
        String sessionId = request.getSessionId();
        String actor = request.getTriggerBy() != null ? request.getTriggerBy() : "harness-ask";
        List<Long> targetIds = resolveTargetFlowIds(message, sessionId);
        if (targetIds.isEmpty()) {
            return Optional.of(AgentResponse.builder()
                    .replyText("未找到可提交的 ETL 草案。请先在问数对话中生成草案（名称形如「问数建仓-<会话>」），"
                            + "或在 ETL 流程页创建后点提交。本会话尚未记录任何草案 ID。")
                    .agentUsed(AgentType.ETL)
                    .uiHints(Map.of("link", "/etl/flows"))
                    .build());
        }
        List<ConversationEvent> events = new ArrayList<>();
        StringBuilder reply = new StringBuilder("已调用平台 API 提交治理审批（非模拟）：\n\n");
        for (Long flowId : targetIds) {
            try {
                EtlFlow flow = flowService.submitForApproval(flowId, actor);
                events.add(ConversationEvent.builder()
                        .type("flow_submitted")
                        .payload(Map.of("flowId", flowId, "status", flow.getStatus()))
                        .build());
                reply.append("- 流程 #").append(flowId).append(" → ").append(flow.getStatus()).append('\n');
            } catch (BizException ex) {
                reply.append("- 流程 #").append(flowId).append(" 未提交：").append(ex.getMessage()).append('\n');
            }
        }
        reply.append("\n若项目已关闭审批，提交后会自动通过并全量运行。仍需审批的项目，请到「治理审批」通过后再运行。");
        return Optional.of(AgentResponse.builder()
                .replyText(reply.toString())
                .agentUsed(AgentType.ETL)
                .events(events)
                .uiHints(Map.of("link", "/governance/approvals"))
                .build());
    }

    private List<Long> resolveTargetFlowIds(String message, String sessionId) {
        Set<Long> ids = new LinkedHashSet<>(parseHashIds(message));
        if (ids.isEmpty() && StringUtils.hasText(sessionId)) {
            ids.addAll(SessionFlowSlots.list(sessionService, sessionId));
            Object active = sessionService.getSlots(sessionId).get("activeFlowId");
            if (active instanceof Number n) {
                ids.add(n.longValue());
            }
            Object planner = sessionService.getSlots(sessionId).get("plannerFlowId");
            if (planner instanceof Number n) {
                ids.add(n.longValue());
            }
            for (EtlFlow f : flowService.listFlows()) {
                if (sessionId.equals(f.getSourceSessionKey())) {
                    ids.add(f.getId());
                }
            }
        }
        List<Long> ordered = new ArrayList<>();
        for (Long id : ids) {
            EtlFlow flow = flowService.listFlows().stream()
                    .filter(f -> id.equals(f.getId()))
                    .findFirst()
                    .orElse(null);
            if (flow == null) {
                continue;
            }
            String st = flow.getStatus();
            if (EtlFlowStatus.DRAFT.name().equals(st) || EtlFlowStatus.REJECTED.name().equals(st)) {
                ordered.add(id);
            }
        }
        return ordered;
    }

    private static List<Long> parseHashIds(String message) {
        Matcher m = FLOW_HASH.matcher(message);
        List<Long> out = new ArrayList<>();
        while (m.find()) {
            try {
                out.add(Long.parseLong(m.group(1)));
            } catch (NumberFormatException ignored) {
                // skip
            }
        }
        return out;
    }
}