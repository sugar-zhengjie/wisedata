package com.wisedata.harness.orchestration;

import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.workflow.WorkflowRunCoordinator;
import org.springframework.util.StringUtils;

import java.util.Map;

/** 单次用户 dispatch 全链路关联 ID（写入 session slots 与 trace meta）。 */
public final class HarnessDispatchCorrelation {

    public static final String SLOT_DISPATCH_CORRELATION_ID = "dispatchCorrelationId";

    private HarnessDispatchCorrelation() {
    }

    public static String ensure(HarnessSessionService sessionService, String sessionId) {
        if (!StringUtils.hasText(sessionId)) {
            return "";
        }
        Map<String, Object> slots = sessionService.getSlots(sessionId);
        Object existing = slots.get(SLOT_DISPATCH_CORRELATION_ID);
        if (existing != null && StringUtils.hasText(existing.toString())) {
            return existing.toString().trim();
        }
        Long runId = WorkflowRunCoordinator.parseWorkflowRunId(slots);
        Object loopCorr = slots.get(AgentLoopSlots.LOOP_CORRELATION_ID);
        String built = (runId != null ? "run:" + runId : "run:0")
                + (loopCorr != null ? ":loop:" + loopCorr : "");
        sessionService.mergeSlots(sessionId, Map.of(SLOT_DISPATCH_CORRELATION_ID, built));
        return built;
    }
}