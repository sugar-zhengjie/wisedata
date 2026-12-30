package com.wisedata.analytics.explore;

import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import com.wisedata.core.agent.WiseDataReactAgentLimits;
import com.wisedata.common.enums.AgentType;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.model.AiModelRegistry;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.session.HarnessSessionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import com.alibaba.cloud.ai.graph.RunnableConfig;

import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class AskExploreReactOrchestrator {

    public static final String SLOT_EXPLORE_REACT = "askExploreReactMode";

    private final AnalyticsProperties analyticsProperties;
    private final AiModelRegistry modelRegistry;
    private final AskExploreReactTools exploreTools;
    private final HarnessSessionService sessionService;

    public boolean isExploreMode(String sessionId) {
        if (!analyticsProperties.isAskExploreReactEnabled() || !StringUtils.hasText(sessionId)) {
            return false;
        }
        return Boolean.TRUE.equals(sessionService.getSlots(sessionId).get(SLOT_EXPLORE_REACT));
    }

    public AgentResponse invoke(AgentRequest request) {
        String sessionId = request.getSessionId();
        String threadId = sessionId + ":explore";
        RunnableConfig config = RunnableConfig.builder().threadId(threadId).build();
        String instruction = """
                你是只读数据探索助手。仅可调用 describeDataset、semanticSqlReadOnly。
                禁止任何写入、建仓、ETL。回答简洁中文。
                """;
        var agentBuilder = ReactAgent.builder()
                .name("ask_explore_react")
                .model(modelRegistry.getChatModel())
                .instruction(instruction)
                .methodTools(exploreTools);
        WiseDataReactAgentLimits.apply(
                agentBuilder,
                analyticsProperties.getAskExploreReactMaxSteps(),
                analyticsProperties.isAskExploreReactEnabled());
        ReactAgent agent = agentBuilder.build();
        try {
            AssistantMessage response = agent.call(new UserMessage(request.getUserMessage()), config);
            String text = response.getText() == null ? "" : response.getText();
            return AgentResponse.builder()
                    .replyText(text)
                    .agentUsed(AgentType.ANALYTICS)
                    .events(List.of(ConversationEvent.builder()
                            .type("explore_react_result")
                            .payload(Map.of("mode", "bounded_react"))
                            .build()))
                    .build();
        } catch (GraphRunnerException ex) {
            log.warn("explore react failed session={}: {}", sessionId, ex.getMessage());
            return AgentResponse.builder()
                    .replyText(WiseDataReactAgentLimits.userFacingLimitMessage("探索模式", ex))
                    .agentUsed(AgentType.ANALYTICS)
                    .build();
        }
    }
}