package com.wisedata.server.warehouse;

import com.wisedata.core.warehouse.WarehouseReuseService;
import com.wisedata.harness.conversation.ConversationContextService;
import com.wisedata.harness.facade.AgentResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class WarehouseAskService {

    private final WarehouseReuseService warehouseReuseService;
    private final WarehousePlanOrchestrator warehousePlanOrchestrator;
    private final ConversationContextService conversationContextService;

    public AgentResponse handle(String userMessage, String sessionId) {
        String ragQuery = conversationContextService.resolveRagQuery(sessionId, userMessage);
        var plan = warehouseReuseService.plan(userMessage, ragQuery);
        return warehousePlanOrchestrator.respondForExplicitWarehouseAsk(plan, userMessage, sessionId);
    }
}