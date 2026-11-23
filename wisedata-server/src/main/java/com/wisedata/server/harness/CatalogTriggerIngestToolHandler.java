package com.wisedata.server.harness;

import com.wisedata.core.volume.VolumeIngestService;
import com.wisedata.harness.tool.ToolHandler;
import com.wisedata.harness.tool.ToolInvocation;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CatalogTriggerIngestToolHandler implements ToolHandler {

    private final VolumeIngestService volumeIngestService;

    @Override
    public String toolName() {
        return "catalog.triggerIngest";
    }

    @Override
    public Object invoke(ToolInvocation invocation) {
        Long volumeId = ((Number) invocation.getArgs().get("volumeId")).longValue();
        String sessionId = invocation.getContext().getSessionId();
        return volumeIngestService.submitIngest(volumeId, sessionId, invocation.getContext().getTriggerBy());
    }
}