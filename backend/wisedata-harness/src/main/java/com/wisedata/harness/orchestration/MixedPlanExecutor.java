package com.wisedata.harness.orchestration;

import com.wisedata.common.enums.AgentType;
import com.wisedata.harness.facade.AgentFacade;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MixedPlanExecutor {

    private final List<AgentFacade> facades;
    private final ObjectProvider<AnalyticsDispatchPlanner> analyticsDispatchPlanner;

    public AgentResponse execute(AgentRequest request, Map<String, Object> slots, RoutedIntent routed) {
        List<ConversationEvent> events = new ArrayList<>();
        StringBuilder reply = new StringBuilder("混合任务计划：\n");
        AgentRequest catalogReq = request.toBuilder().hintedAgent(AgentType.CATALOG).build();
        AgentResponse cat = facade(AgentType.CATALOG).handle(catalogReq);
        reply.append("1) 目录: ").append(cat.getReplyText()).append("\n");
        if (cat.getEvents() != null) {
            events.addAll(cat.getEvents());
        }
        if (cat.getPlatformJobRefs() != null && !cat.getPlatformJobRefs().isEmpty()) {
            events.add(ConversationEvent.builder()
                    .type("job_started")
                    .payload(Map.of("jobs", cat.getPlatformJobRefs()))
                    .build());
            reply.append("2) 摄取作业已提交，Harness 将在完成后自动续跑问数。\n");
            AgentResponse ingestOnly = AgentResponse.builder()
                    .replyText(reply.toString())
                    .agentUsed(AgentType.ORCHESTRATOR)
                    .events(events)
                    .platformJobRefs(cat.getPlatformJobRefs())
                    .build();
            return WorkflowTemplates.afterIngestStep(ingestOnly, request.getUserMessage());
        }
        AgentRequest analyticsReq = request.toBuilder().hintedAgent(AgentType.ANALYTICS).build();
        RoutedIntent analyticsRoute = new RoutedIntent(AgentType.ANALYTICS, false, 0.85);
        AgentResponse ana;
        AnalyticsDispatchPlanner planner = analyticsDispatchPlanner.getIfAvailable();
        if (planner != null && planner.appliesTo(analyticsRoute)) {
            var planned = planner.beforeAnalytics(analyticsReq, analyticsRoute);
            ana = planned.orElseGet(() -> facade(AgentType.ANALYTICS).handle(analyticsReq));
        } else {
            ana = facade(AgentType.ANALYTICS).handle(analyticsReq);
        }
        reply.append("2) 问数: ").append(ana.getReplyText());
        if (ana.getEvents() != null) {
            events.addAll(ana.getEvents());
        }
        return AgentResponse.builder()
                .replyText(reply.toString())
                .agentUsed(AgentType.ORCHESTRATOR)
                .events(events)
                .build();
    }

    private AgentFacade facade(AgentType type) {
        return facades.stream()
                .filter(f -> f.agentType() == type)
                .collect(Collectors.toMap(AgentFacade::agentType, Function.identity()))
                .get(type);
    }
}