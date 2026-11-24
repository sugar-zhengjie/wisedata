package com.wisedata.harness.context;

import com.wisedata.harness.conversation.ConversationContextService;
import com.wisedata.harness.memory.MemoryService;
import com.wisedata.harness.session.HarnessSessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ContextManagerService {

    private final HarnessSessionService sessionService;
    private final MemoryService memoryService;
    private final ConversationContextService conversationContextService;

    public Map<String, Object> buildFullContext(String sessionKey, String principalId) {
        Map<String, Object> ctx = new HashMap<>(sessionService.getSlots(sessionKey));
        ctx.put("principalId", principalId);
        Map<String, String> memories = memoryService.loadAll(principalId);
        ctx.put("longTermMemory", memories);
        ctx.put("conversationWindow", conversationContextService.buildWindow(sessionKey));
        return ctx;
    }

    public void persistCrossSession(String principalId, String sessionKey, Map<String, Object> slotPatch) {
        sessionService.mergeSlots(sessionKey, slotPatch);
        if (slotPatch.containsKey("activeDatasetId")) {
            memoryService.remember(principalId, "context.activeDatasetId",
                    String.valueOf(slotPatch.get("activeDatasetId")), sessionKey);
        }
    }
}