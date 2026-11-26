package com.wisedata.server.warehouse;

import com.wisedata.common.enums.AgentType;
import com.wisedata.common.event.EtlFlowRunCompletedEvent;
import com.wisedata.core.config.AskReadyProperties;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.orchestration.OrchestratorService;
import com.wisedata.harness.session.HarnessSessionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class PlannerResumeService {

    private final AskReadyProperties askReadyProperties;
    private final HarnessSessionService harnessSessionService;
    private final OrchestratorService orchestratorService;

    @Async
    @EventListener
    public void onEtlFlowCompleted(EtlFlowRunCompletedEvent event) {
        if (!askReadyProperties.isAutoResumeAfterEtl()) {
            return;
        }
        if (event.getSessionKey() == null || event.getSessionKey().isBlank()) {
            return;
        }
        if (event.getRunMode() != com.wisedata.common.enums.RunMode.FULL) {
            return;
        }
        Map<String, Object> slots = harnessSessionService.getSlots(event.getSessionKey());
        Object pending = slots.get("plannerPendingQuestion");
        if (pending == null || !StringUtils.hasText(pending.toString())) {
            return;
        }
        Object flowSlot = slots.get("plannerFlowId");
        if (flowSlot instanceof Number n && event.getFlowId() != null && n.longValue() != event.getFlowId()) {
            log.debug("skip resume: flowId mismatch session={} expected={} actual={}",
                    event.getSessionKey(), n.longValue(), event.getFlowId());
            return;
        }

        if (!event.isSuccess()) {
            String msg = "ETL 流程 #" + event.getFlowId() + " 执行未成功，无法自动续跑问数。"
                    + (event.getErrorMsg() != null ? " 原因：" + event.getErrorMsg() : "");
            appendSystemAssistant(event.getSessionKey(), msg, List.of(
                    ConversationEvent.builder()
                            .type("analytics_resume_failed")
                            .payload(Map.of("flowId", event.getFlowId(), "etlJobRunId", event.getEtlJobRunId(),
                                    "error", event.getErrorMsg()))
                            .build()));
            Map<String, Object> patch = new HashMap<>();
            patch.put("plannerAwaitingEtl", false);
            harnessSessionService.mergeSlots(event.getSessionKey(), patch);
            return;
        }

        Map<String, Object> patch = new HashMap<>();
        patch.put("plannerSkipReadinessOnce", true);
        patch.put("plannerAwaitingEtl", false);
        if (event.getOutputDatasetId() != null) {
            patch.put("activeDatasetId", event.getOutputDatasetId());
        }
        harnessSessionService.mergeSlots(event.getSessionKey(), patch);

        AgentResponse response = orchestratorService.dispatchPlannerResume(
                event.getSessionKey(), pending.toString(), event.getFlowId(), event.getEtlJobRunId());
        log.info("planner resume analytics session={} flow={} run={}",
                event.getSessionKey(), event.getFlowId(), event.getEtlJobRunId());
    }

    private void appendSystemAssistant(String sessionKey, String text, List<ConversationEvent> events) {
        harnessSessionService.appendMessage(sessionKey, "assistant", text, AgentType.ORCHESTRATOR.name(), null);
        log.info("planner resume notice session={}: {}", sessionKey, text);
    }
}