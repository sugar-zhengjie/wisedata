package com.wisedata.server.harness;

import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.orchestration.HarnessIngestResumeCoordinator;
import com.wisedata.harness.orchestration.OrchestratorService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class HarnessLoopWakeDispatcherImpl implements HarnessIngestResumeCoordinator.HarnessLoopWakeDispatcher {

    private final OrchestratorService orchestratorService;
    private final ObjectMapper objectMapper;

    @Override
    public AgentResponse dispatchWake(AgentRequest request) {
        return orchestratorService.dispatchLoopWake(request, objectMapper);
    }
}