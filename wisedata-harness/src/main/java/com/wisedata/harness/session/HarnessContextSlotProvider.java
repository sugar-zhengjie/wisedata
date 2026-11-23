package com.wisedata.harness.session;

import com.wisedata.core.context.ContextSlotProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
@ConditionalOnProperty(name = "wisedata.context.enabled", havingValue = "true")
@RequiredArgsConstructor
public class HarnessContextSlotProvider implements ContextSlotProvider {

    private final HarnessSessionService sessionService;

    @Override
    public Map<String, Object> buildSlots(String sessionId, Long flowId, Long nodeId) {
        Map<String, Object> slots = sessionId != null ? sessionService.getSlots(sessionId) : Map.of();
        if (flowId != null) {
            slots = new java.util.HashMap<>(slots);
            slots.put("flowId", flowId);
        }
        if (nodeId != null) {
            slots = new java.util.HashMap<>(slots);
            slots.put("nodeId", nodeId);
        }
        return slots;
    }
}