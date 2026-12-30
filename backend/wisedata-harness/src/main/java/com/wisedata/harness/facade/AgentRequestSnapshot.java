package com.wisedata.harness.facade;

import lombok.Builder;
import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Checkpoint-safe subset of {@link AgentRequest} for Graph {@code OverAllState}.
 */
@Data
@Builder
public class AgentRequestSnapshot {

    private String sessionId;
    private String userMessage;
    private String principalId;
    private String triggerBy;
    @Builder.Default
    private Map<String, Object> constraints = new LinkedHashMap<>();

    public static AgentRequestSnapshot from(AgentRequest request) {
        if (request == null) {
            return AgentRequestSnapshot.builder().build();
        }
        Map<String, Object> c = request.getConstraints() == null
                ? new LinkedHashMap<>()
                : new LinkedHashMap<>(request.getConstraints());
        return AgentRequestSnapshot.builder()
                .sessionId(request.getSessionId())
                .userMessage(request.getUserMessage())
                .principalId(request.getPrincipalId())
                .triggerBy(request.getTriggerBy())
                .constraints(c)
                .build();
    }

    public AgentRequest toAgentRequest() {
        return AgentRequest.builder()
                .sessionId(sessionId)
                .userMessage(userMessage)
                .principalId(principalId)
                .triggerBy(triggerBy)
                .constraints(constraints == null ? Map.of() : constraints)
                .build();
    }
}