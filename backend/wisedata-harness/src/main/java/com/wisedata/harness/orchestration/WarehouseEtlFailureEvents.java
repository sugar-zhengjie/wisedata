package com.wisedata.harness.orchestration;

import com.wisedata.common.i18n.UserFacingMessages;
import com.wisedata.common.observability.RequestMdc;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import org.slf4j.MDC;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class WarehouseEtlFailureEvents {

    public static final String EVENT_TYPE = "warehouse_etl_failed";

    private WarehouseEtlFailureEvents() {
    }

    public static ConversationEvent event(String commandType, Throwable cause) {
        String message = UserFacingMessages.etlMaterializeFailed(cause);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("message", message);
        payload.put("retryable", true);
        if (StringUtils.hasText(commandType)) {
            payload.put("commandType", commandType);
        }
        String requestId = MDC.get(RequestMdc.REQUEST_ID);
        if (StringUtils.hasText(requestId)) {
            payload.put("requestId", requestId);
        }
        return ConversationEvent.builder().type(EVENT_TYPE).payload(payload).build();
    }

    public static AgentResponse dropFailureIfDraftSucceeded(AgentResponse response) {
        if (response == null || response.getEvents() == null || response.getEvents().isEmpty()) {
            return response;
        }
        boolean draftOk = response.getEvents().stream()
                .anyMatch(e -> e != null && "etl_draft_created".equals(e.getType()));
        if (!draftOk) {
            return response;
        }
        List<ConversationEvent> events = response.getEvents().stream()
                .filter(e -> e == null || !EVENT_TYPE.equals(e.getType()))
                .toList();
        return AgentResponse.builder()
                .replyText(response.getReplyText())
                .agentUsed(response.getAgentUsed())
                .events(events)
                .uiHints(response.getUiHints())
                .commands(response.getCommands())
                .build();
    }

    public static AgentResponse mergeFailure(AgentResponse base, String commandType, Throwable cause) {
        String message = UserFacingMessages.etlMaterializeFailed(cause);
        List<ConversationEvent> events = new ArrayList<>();
        if (base.getEvents() != null) {
            events.addAll(base.getEvents());
        }
        events.add(event(commandType, cause));
        String reply = base.getReplyText();
        if (StringUtils.hasText(message)) {
            reply = (reply == null || reply.isBlank() ? message : reply + "\n\n" + message);
        }
        return AgentResponse.builder()
                .replyText(reply)
                .agentUsed(base.getAgentUsed())
                .events(events)
                .uiHints(base.getUiHints())
                .commands(base.getCommands())
                .build();
    }
}