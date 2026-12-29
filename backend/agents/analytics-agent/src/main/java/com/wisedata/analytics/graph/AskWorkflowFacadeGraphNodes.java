package com.wisedata.analytics.graph;

import com.wisedata.analytics.AskAnalyticsResponseBuilder;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.graph.AskWorkflowGraphState;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
@RequiredArgsConstructor
public class AskWorkflowFacadeGraphNodes {

    private final AskAnalyticsResponseBuilder responseBuilder;
    private final AskGraphCheckpointService checkpointService;

    public void mapTerminal(AskWorkflowGraphState workflow, AskWorkflowHarnessContext harness) {
        long start = System.nanoTime();
        AnalyticsExecution execution = workflow.getExecution();
        if (execution != null) {
            harness.setAgentResponse(responseBuilder.fromExecution(
                    harness.getAgentRequest(), execution, workflow.getStreamEvents()));
        }
        workflow.pushNode("map_terminal", "clarify_or_verified", execution != null && execution.isClarify(), elapsed(start));
    }

    public void mapSlots(AskWorkflowGraphState workflow, AskWorkflowHarnessContext harness) {
        long start = System.nanoTime();
        responseBuilder.graphMergeQuerySlots(harness.getAgentRequest(), workflow.getExecution(), harness);
        workflow.pushNode("map_slots", "session_slots", false, elapsed(start));
    }

    public void buildEvents(AskWorkflowGraphState workflow, AskWorkflowHarnessContext harness) {
        long start = System.nanoTime();
        responseBuilder.graphBuildConversationEvents(harness.getAgentRequest(), workflow.getExecution(), harness);
        workflow.pushNode("events", "conversation_events", false, elapsed(start));
    }

    public void persistReport(AskWorkflowGraphState workflow, AskWorkflowHarnessContext harness) {
        long start = System.nanoTime();
        responseBuilder.graphPersistBiReport(harness.getAgentRequest(), workflow.getExecution(), harness);
        workflow.pushNode("report", "bi_report_persist", false, elapsed(start));
    }

    public void narrativeLlm(AskWorkflowGraphState workflow, AskWorkflowHarnessContext harness) {
        long start = System.nanoTime();
        responseBuilder.graphNarrativeLlm(harness.getAgentRequest(), workflow.getExecution(), harness);
        workflow.pushNode("narrative", "narrative_llm", false, elapsed(start));
    }

    public void warehouseCommands(AskWorkflowGraphState workflow, AskWorkflowHarnessContext harness) {
        long start = System.nanoTime();
        responseBuilder.graphWarehouseCommands(harness.getAgentRequest(), workflow.getExecution(), harness);
        workflow.pushNode("warehouse", "warehouse_etl_commands", false, elapsed(start));
    }

    public void finalizeResponse(AskWorkflowGraphState workflow, AskWorkflowHarnessContext harness) {
        long start = System.nanoTime();
        harness.setAgentResponse(responseBuilder.graphFinalizeAgentResponse(
                harness.getAgentRequest(), workflow.getExecution(), harness, workflow.getStreamEvents()));
        String sessionId = harness.getAgentRequest().getSessionId();
        if (StringUtils.hasText(sessionId)) {
            checkpointService.clear(sessionId);
        }
        workflow.pushNode("finalize", "map_agent_response", false, elapsed(start));
    }

    private static long elapsed(long startNano) {
        return (System.nanoTime() - startNano) / 1_000_000L;
    }
}