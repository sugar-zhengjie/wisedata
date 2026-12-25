package com.wisedata.harness.orchestration;

import com.wisedata.common.event.IngestJobCompletedEvent;
import com.wisedata.common.enums.AgentType;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.session.HarnessSessionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Map;

/**
 * 摄取作业完成后唤醒 Agent Loop，续跑问数。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HarnessIngestResumeCoordinator {

    private final HarnessSessionService sessionService;
    private final HarnessAgentLoopRunner loopRunner;
    private final HarnessLoopWakeDispatcher wakeDispatcher;

    @EventListener
    public void onIngestCompleted(IngestJobCompletedEvent event) {
        String sessionId = event.getSessionId();
        if (!StringUtils.hasText(sessionId)) {
            return;
        }
        if (!loopRunner.tryWakeForEvent(sessionId, HarnessWorkflowCoordinator.WAIT_EVENT_INGEST_COMPLETED, null)) {
            return;
        }
        Map<String, Object> slots = sessionService.getSlots(sessionId);
        Object q = slots.get(AgentLoopSlots.LOOP_PENDING_QUESTION);
        String question = q != null ? q.toString() : "继续问数";
        AgentRequest wake = loopRunner.buildWakeRequest(sessionId, AgentType.ANALYTICS, question);
        log.info("ingest loop wake session={} job={}", sessionId, event.getIngestJobId());
        wakeDispatcher.dispatchWake(wake);
    }

    /** 由 server 模块提供，避免 harness 对 Orchestrator 循环依赖。 */
    public interface HarnessLoopWakeDispatcher {
        AgentResponse dispatchWake(AgentRequest request);
    }
}