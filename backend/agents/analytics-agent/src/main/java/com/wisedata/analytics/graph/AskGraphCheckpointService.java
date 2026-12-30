package com.wisedata.analytics.graph;

import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.core.analytics.dto.AskIntent;
import com.wisedata.core.analytics.graph.AskGraphCheckpointKeys;
import com.wisedata.core.analytics.graph.AskGraphClarifyMerge;
import com.wisedata.core.analytics.graph.AskWorkflowGraphState;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.workflow.WorkflowRunCoordinator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class AskGraphCheckpointService {

    private final HarnessSessionService sessionService;
    private final ObjectMapper objectMapper;
    private final AnalyticsProperties analyticsProperties;

    public boolean shouldResume(AgentRequest request) {
        if (!analyticsProperties.isAskGraphClarifyCheckpointEnabled()) {
            return false;
        }
        String sessionId = request.getSessionId();
        if (!StringUtils.hasText(sessionId)) {
            return false;
        }
        if (request.getConstraints() != null
                && Boolean.TRUE.equals(request.getConstraints().get(AskGraphCheckpointKeys.CONSTRAINT_RESUME_ASK_GRAPH))) {
            return true;
        }
        Map<String, Object> slots = sessionService.getSlots(sessionId);
        if (!Boolean.TRUE.equals(slots.get(WorkflowRunCoordinator.SLOT_AWAITING_CLARIFY))) {
            return false;
        }
        return slots.get(AskGraphCheckpointKeys.SLOT_ASK_GRAPH_CHECKPOINT) != null;
    }

    public AskWorkflowGraphState applyResume(AgentRequest request, AskWorkflowGraphState seed) {
        AskGraphCheckpointRecord record = load(request.getSessionId());
        if (record == null) {
            return seed;
        }
        String merged = AskGraphClarifyMerge.merge(record.getBaseQuestion(), request.getUserMessage());
        seed.setBaseQuestion(record.getBaseQuestion());
        seed.setQuestion(merged);
        seed.setWorkQuestion(merged);
        seed.setPrevious(record.getPrevious());
        seed.setIntent(record.getIntent());
        seed.setOptions(record.getOptions() != null ? record.getOptions() : seed.getOptions());
        seed.setGraphResume(true);
        String from = StringUtils.hasText(record.getResumeFromNode()) ? record.getResumeFromNode() : "evidence";
        seed.setResumeFromNode(from);
        seed.setPlannedQuery(null);
        seed.setExecution(null);
        seed.setRoute("continue");
        log.info("ask graph resume session={} fromNode={} mergedLen={}",
                request.getSessionId(), seed.getResumeFromNode(), merged.length());
        return seed;
    }

    public void saveAfterClarify(String sessionId, AskWorkflowGraphState workflow, RunnableConfig config,
                                 String interruptedBeforeNode) {
        if (!analyticsProperties.isAskGraphClarifyCheckpointEnabled() || !StringUtils.hasText(sessionId)) {
            return;
        }
        String base = StringUtils.hasText(workflow.getBaseQuestion())
                ? workflow.getBaseQuestion()
                : workflow.getQuestion();
        AskGraphCheckpointRecord record = AskGraphCheckpointRecord.builder()
                .baseQuestion(base)
                .resumeFromNode(resolveResumeFromNode(workflow))
                .previous(workflow.getPrevious())
                .intent(workflow.getIntent())
                .options(workflow.getOptions())
                .graphThreadId(config.threadId().orElse(sessionId))
                .graphCheckpointId(config.checkPointId().orElse(null))
                .interruptedBeforeNode(interruptedBeforeNode)
                .build();
        Map<String, Object> slot = new HashMap<>();
        slot.put(AskGraphCheckpointKeys.SLOT_ASK_GRAPH_CHECKPOINT, objectMapper.convertValue(record, Map.class));
        sessionService.mergeSlots(sessionId, slot);
        log.info("ask graph checkpoint saved session={} resumeFrom={}", sessionId, record.getResumeFromNode());
    }

    public void clear(String sessionId) {
        if (!StringUtils.hasText(sessionId)) {
            return;
        }
        Map<String, Object> patch = new HashMap<>();
        patch.put(AskGraphCheckpointKeys.SLOT_ASK_GRAPH_CHECKPOINT, null);
        sessionService.mergeSlots(sessionId, patch);
    }

    /**
     * Graph checkpoint thread：澄清续答复用 {@link AskGraphCheckpointRecord#getGraphThreadId()}；
     * 新发一问按 {@link WorkflowRunCoordinator#SLOT_WORKFLOW_RUN_ID} 隔离，避免 MemorySaver 串上一轮状态。
     */
    public String resolveGraphThreadId(AgentRequest request, boolean resume) {
        String sessionId = request.getSessionId();
        if (!StringUtils.hasText(sessionId)) {
            return "anonymous";
        }
        if (resume) {
            AskGraphCheckpointRecord record = load(sessionId);
            if (record != null && StringUtils.hasText(record.getGraphThreadId())) {
                return record.getGraphThreadId();
            }
        }
        Map<String, Object> slots = sessionService.getSlots(sessionId);
        Long runId = WorkflowRunCoordinator.parseWorkflowRunId(slots);
        if (runId != null) {
            return sessionId + ":" + runId;
        }
        return sessionId + ":" + System.nanoTime();
    }

    public RunnableConfig buildRunnableConfig(AgentRequest request, boolean resume) {
        String threadId = resolveGraphThreadId(request, resume);
        RunnableConfig.Builder builder = RunnableConfig.builder().threadId(threadId);
        if (resume && analyticsProperties.resolvedCheckpointSaver().registersGraphSaver()) {
            AskGraphCheckpointRecord record = load(request.getSessionId());
            if (record != null && StringUtils.hasText(record.getGraphCheckpointId())) {
                builder.checkPointId(record.getGraphCheckpointId());
            }
        }
        return builder.build();
    }

    public boolean hasSaverCheckpointResume(AgentRequest request, boolean resume) {
        if (!resume || !analyticsProperties.resolvedCheckpointSaver().registersGraphSaver()) {
            return false;
        }
        AskGraphCheckpointRecord record = load(request.getSessionId());
        return record != null && StringUtils.hasText(record.getGraphCheckpointId());
    }

    private AskGraphCheckpointRecord load(String sessionId) {
        Object raw = sessionService.getSlots(sessionId).get(AskGraphCheckpointKeys.SLOT_ASK_GRAPH_CHECKPOINT);
        if (raw == null) {
            return null;
        }
        try {
            return objectMapper.convertValue(raw, AskGraphCheckpointRecord.class);
        } catch (IllegalArgumentException ex) {
            log.warn("ask graph checkpoint corrupt session={}: {}", sessionId, ex.getMessage());
            return null;
        }
    }

    private static String resolveResumeFromNode(AskWorkflowGraphState workflow) {
        AskIntent intent = workflow.getIntent();
        if (intent != null && workflow.getEvidencePack() == null) {
            return "evidence";
        }
        if (intent != null) {
            return "plan";
        }
        return "plan";
    }
}