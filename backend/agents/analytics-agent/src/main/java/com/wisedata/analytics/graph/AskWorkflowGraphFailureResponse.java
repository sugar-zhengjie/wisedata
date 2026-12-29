package com.wisedata.analytics.graph;

import com.wisedata.common.enums.AgentType;
import com.wisedata.common.i18n.UserFacingMessages;
import com.wisedata.common.observability.RequestMdc;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import org.slf4j.MDC;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class AskWorkflowGraphFailureResponse {

    public static final String EVENT_TYPE = "ask_workflow_error";

    private AskWorkflowGraphFailureResponse() {
    }

    public static AgentResponse from(Throwable cause) {
        String userMessage = UserFacingMessages.askWorkflowFailed(cause);
        String requestId = MDC.get(RequestMdc.REQUEST_ID);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("message", userMessage);
        payload.put("retryable", true);
        if (requestId != null && !requestId.isBlank()) {
            payload.put("requestId", requestId);
        }
        return AgentResponse.builder()
                .replyText(userMessage)
                .agentUsed(AgentType.ANALYTICS)
                .events(List.of(ConversationEvent.builder()
                        .type(EVENT_TYPE)
                        .payload(payload)
                        .build()))
                .build();
    }
}