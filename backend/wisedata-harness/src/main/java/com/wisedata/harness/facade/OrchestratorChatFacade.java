package com.wisedata.harness.facade;

import com.wisedata.common.enums.AgentType;
import com.wisedata.harness.llm.AgentLlmSupport;
import com.wisedata.harness.orchestration.AnalyticsIntentMatcher;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;

/**
 * 纯闲聊 / 产品引导：不走问数规划、NL2SQL，也不创建 Workflow。
 */
@Service
@RequiredArgsConstructor
public class OrchestratorChatFacade implements AgentFacade {

    private static final String ROLE = "慧数平台对话助手（仅闲聊与使用说明："
            + "不要编造数据查询结果、SQL 或图表；"
            + "若用户实际想查数，简短说明应用自然语言描述指标/维度/时间在对话里问数）";

    private final AgentLlmSupport agentLlmSupport;
    private final AnalyticsIntentMatcher analyticsIntentMatcher;

    @Override
    public AgentType agentType() {
        return AgentType.ORCHESTRATOR;
    }

    @Override
    public AgentResponse handle(AgentRequest request) {
        String msg = request.getUserMessage();
        if (StringUtils.hasText(msg) && analyticsIntentMatcher.looksLikeAnalytics(msg)) {
            return AgentResponse.builder()
                    .replyText("这条消息是**问数/统计**类问题，但刚才被路由到了闲聊助手（异常情况）。"
                            + "请重新发送同一句；若仍异常，请新开会话。"
                            + "正确路径应走问数 Agent 并出现流程步骤与 SQL/图表。")
                    .agentUsed(AgentType.ORCHESTRATOR)
                    .events(List.of(ConversationEvent.builder()
                            .type("buddy_chat")
                            .payload(java.util.Map.of("intent", "misroute_hint"))
                            .build()))
                    .build();
        }
        String llm = agentLlmSupport.tryLlmReply(request, ROLE);
        String reply = StringUtils.hasText(llm)
                ? llm
                : "你好，我是慧数助手。若要**问数**，请直接描述你想看的指标、维度和时间范围；"
                + "数据清洗与全量运行请在「数据清洗流程」；问数全过程（含建仓）请在对话里用业务问题发起。";
        return AgentResponse.builder()
                .replyText(reply)
                .agentUsed(AgentType.ORCHESTRATOR)
                .events(List.of(ConversationEvent.builder()
                        .type("buddy_chat")
                        .payload(Map.of("intent", "small_talk"))
                        .build()))
                .build();
    }
}