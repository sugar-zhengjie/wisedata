package com.wisedata.harness.orchestration;

import com.wisedata.common.agent.AgentLoopDirective;
import com.wisedata.common.agent.LoopMode;
import com.wisedata.common.enums.AgentType;
import com.wisedata.harness.facade.AgentResponse;

/** 预置 Agent 工作流模板（由 Harness 编排，非 Agent 内硬编码）。 */
public final class WorkflowTemplates {

    private WorkflowTemplates() {
    }

    public static AgentResponse afterIngestStep(AgentResponse catalogResponse, String userQuestion) {
        AgentLoopDirective directive = AgentLoopDirective.builder()
                .mode(LoopMode.WAIT_JOB)
                .waitEventType(HarnessWorkflowCoordinator.WAIT_EVENT_INGEST_COMPLETED)
                .nextAgent(AgentType.ANALYTICS)
                .build();
        catalogResponse.setLoopDirective(directive);
        if (userQuestion != null) {
            // 由 loop runner 写入 LOOP_PENDING_QUESTION
        }
        return catalogResponse;
    }
}