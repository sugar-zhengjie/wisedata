package com.wisedata.etl.facade;

import com.wisedata.common.enums.AgentType;
import com.wisedata.common.enums.EtlFlowStatus;
import com.wisedata.core.entity.EtlFlow;
import com.wisedata.etl.flow.FlowService;
import com.wisedata.harness.facade.AgentFacade;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.llm.AgentLlmSupport;
import com.wisedata.harness.orchestration.AnalyticsIntentMatcher;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.session.SessionFlowSlots;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class EtlAgentFacade implements AgentFacade {

    private final FlowService flowService;
    private final HarnessSessionService sessionService;
    private final AgentLlmSupport agentLlmSupport;
    private final HarnessEtlSubmitHandler harnessEtlSubmitHandler;
    private final EtlCommandHandler etlCommandHandler;
    private final AnalyticsIntentMatcher analyticsIntentMatcher;

    @Override
    public AgentType agentType() {
        return AgentType.ETL;
    }

    @Override
    public AgentResponse handle(AgentRequest request) {
        var commandHandled = etlCommandHandler.tryHandle(request);
        if (commandHandled.isPresent()) {
            return commandHandled.get();
        }
        var handled = harnessEtlSubmitHandler.tryHandle(request);
        if (handled.isPresent()) {
            return handled.get();
        }
        String userMessage = request.getUserMessage();
        if (StringUtils.hasText(userMessage) && analyticsIntentMatcher.looksLikeAnalytics(userMessage)) {
            return AgentResponse.builder()
                    .replyText("这条消息是问数/统计口径类问题，应由问数 Agent 走建仓规划（不是 ETL 闲聊 Agent）。"
                            + "若刚才是误路由，请原样再发一次；已在会话中的草案请到 ETL 流程页或治理审批处理。")
                    .agentUsed(AgentType.ETL)
                    .uiHints(Map.of("link", "/etl/flows"))
                    .build();
        }
        if (StringUtils.hasText(userMessage) && analyticsIntentMatcher.looksLikeEtlSubmit(userMessage)) {
            return AgentResponse.builder()
                    .replyText("未能提交审批：消息像提交指令，但没有可提交的 DRAFT/REJECTED 流程。"
                            + "请先在问数对话生成草案，或打开 ETL 流程页确认状态。")
                    .agentUsed(AgentType.ETL)
                    .uiHints(Map.of("link", "/etl/flows"))
                    .build();
        }

        String sessionId = request.getSessionId();
        List<EtlFlow> all = flowService.listFlows();
        List<EtlFlow> sessionFlows = StringUtils.hasText(sessionId)
                ? all.stream().filter(f -> sessionId.equals(f.getSourceSessionKey())).toList()
                : List.of();
        List<EtlFlow> catalog = sessionFlows.isEmpty() ? all : sessionFlows;

        Long flowId = resolveContextFlowId(sessionId, catalog);
        String statusLine = catalog.isEmpty()
                ? "当前项目暂无 ETL 流程。"
                : "本会话/项目相关流程 " + catalog.size() + " 条："
                + catalog.stream()
                .map(f -> "#" + f.getId() + "(" + abbrev(f.getStatus()) + ")")
                .collect(Collectors.joining("，"));
        String contextLine = "";
        if (flowId != null) {
            EtlFlow flow = catalog.stream().filter(f -> f.getId().equals(flowId)).findFirst().orElse(null);
            if (flow != null) {
                contextLine = " 上下文焦点 #" + flow.getId() + "「" + flow.getName() + "」。";
                sessionService.mergeSlots(sessionId, Map.of("activeFlowId", flowId));
            }
        }
        String footer = statusLine + contextLine + " 画布预览/FULL、提交审批请在 ETL 流程页或治理审批操作；"
                + "在对话里说「#4 #5 一并提交」会调用真实提交 API。";

        String llm = agentLlmSupport.tryLlmReply(request, "ETL 数据工程（勿编造 PENDING_APPROVAL 状态，未调用 API 的不要说已提交）");
        String reply = llm != null && !llm.isBlank() ? llm + "\n\n—\n" + footer : footer;
        return AgentResponse.builder()
                .replyText(reply)
                .agentUsed(AgentType.ETL)
                .uiHints(Map.of("link", flowId != null ? "/etl/flows/" + flowId : "/etl/flows"))
                .build();
    }

    private Long resolveContextFlowId(String sessionId, List<EtlFlow> sessionFlows) {
        if (StringUtils.hasText(sessionId)) {
            Object slotFlow = sessionService.getSlots(sessionId).get("activeFlowId");
            if (slotFlow instanceof Number n) {
                return n.longValue();
            }
            List<Long> tracked = SessionFlowSlots.list(sessionService, sessionId);
            if (!tracked.isEmpty()) {
                return tracked.get(tracked.size() - 1);
            }
        }
        return sessionFlows.isEmpty() ? null : sessionFlows.getLast().getId();
    }

    private static String abbrev(String status) {
        if (status == null) {
            return EtlFlowStatus.DRAFT.name();
        }
        return status.length() > 12 ? status.substring(0, 12) : status;
    }
}