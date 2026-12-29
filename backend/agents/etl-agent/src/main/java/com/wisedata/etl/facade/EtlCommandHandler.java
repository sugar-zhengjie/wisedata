package com.wisedata.etl.facade;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.agent.AgentCommand;
import com.wisedata.common.agent.AgentCommandTypes;
import com.wisedata.common.enums.AgentType;
import com.wisedata.common.i18n.UserFacingMessages;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.analytics.FlywheelEventRecorder;
import com.wisedata.core.entity.EtlFlow;
import com.wisedata.core.project.PlatformProjectService;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.etl.flow.EtlFlowGraphMaterializer;
import com.wisedata.etl.flow.FlowService;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.session.FlowAnalyticsQuerySlots;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.session.SessionFlowSlots;
import com.wisedata.harness.workflow.WorkflowRunCoordinator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class EtlCommandHandler {

    private final FlowService flowService;
    private final EtlFlowGraphMaterializer etlFlowGraphMaterializer;
    private final HarnessSessionService sessionService;
    private final PlatformProjectService platformProjectService;
    private final ObjectMapper objectMapper;
    private final FlywheelEventRecorder flywheelEventRecorder;

    public Optional<AgentResponse> tryHandle(AgentRequest request) {
        if (request.getCommands() == null || request.getCommands().isEmpty()) {
            return Optional.empty();
        }
        String sessionId = request.getSessionId();
        List<ConversationEvent> events = new ArrayList<>();
        StringBuilder reply = new StringBuilder();
        for (AgentCommand command : request.getCommands()) {
            if (command.getTargetAgent() != null && command.getTargetAgent() != AgentType.ETL) {
                continue;
            }
            switch (command.getCommandType()) {
                case AgentCommandTypes.ETL_MATERIALIZE_DRAFT -> handleMaterialize(command, sessionId, request, events, reply);
                case AgentCommandTypes.ETL_SUBMIT_APPROVAL -> handleSubmit(command, sessionId, events, reply);
                case AgentCommandTypes.ETL_RUN_FULL -> handleRunFull(command, events, reply);
                default -> log.warn("unknown etl command type {}", command.getCommandType());
            }
        }
        if (events.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(AgentResponse.builder()
                .replyText(reply.toString().trim())
                .agentUsed(AgentType.ETL)
                .events(events)
                .build());
    }

    private void handleMaterialize(AgentCommand command, String sessionId, AgentRequest request,
                                   List<ConversationEvent> events, StringBuilder reply) {
        Map<String, Object> payload = command.getPayload() == null ? Map.of() : command.getPayload();
        WarehouseBuildPlan plan = objectMapper.convertValue(payload.get("plan"), WarehouseBuildPlan.class);
        String question = payload.get("question") != null ? payload.get("question").toString() : "";
        if (plan == null) {
            reply.append("建仓命令缺少 plan。\n");
            return;
        }
        String flowName = "问数建仓-" + (sessionId != null ? sessionId : "standalone");
        try {
            EtlFlow flow = etlFlowGraphMaterializer.saveWarehouseDraft(
                    plan, question, flowName, sessionId, null, plan.getStartDatasetId());
            if (StringUtils.hasText(sessionId)) {
                SessionFlowSlots.track(sessionService, sessionId, flow.getId());
                FlowAnalyticsQuerySlots.bindQuestion(sessionService, sessionId, flow.getId(), question);
                sessionService.mergeSlots(sessionId, Map.of(
                        "plannerPendingQuestion", question,
                        "plannerFlowId", flow.getId(),
                        "activeFlowId", flow.getId(),
                        WorkflowRunCoordinator.SLOT_AWAITING_BUILD_CONFIRM, false));
            }
            events.add(ConversationEvent.builder()
                    .type("etl_draft_created")
                    .payload(Map.of("flowId", flow.getId(), "status", flow.getStatus()))
                    .build());
            reply.append("已生成 ETL 草案 #").append(flow.getId()).append("。\n");
            flywheelEventRecorder.recordEtlLifecycle(sessionId, "materialize_draft", true,
                    Map.of("flowId", flow.getId()));
        } catch (RuntimeException ex) {
            String userMessage = UserFacingMessages.etlMaterializeFailed(ex);
            log.warn("ETL materialize_draft failed session={}: {}", sessionId, ex.getMessage());
            Map<String, Object> failPayload = new LinkedHashMap<>();
            failPayload.put("message", userMessage);
            failPayload.put("commandType", AgentCommandTypes.ETL_MATERIALIZE_DRAFT);
            failPayload.put("retryable", true);
            events.add(ConversationEvent.builder()
                    .type("warehouse_etl_failed")
                    .payload(failPayload)
                    .build());
            reply.append(userMessage).append("\n");
            flywheelEventRecorder.recordEtlLifecycle(sessionId, "materialize_draft", false,
                    Map.of("error", ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage()));
        }
    }

    private void handleSubmit(AgentCommand command, String sessionId,
                              List<ConversationEvent> events, StringBuilder reply) {
        Map<String, Object> payload = command.getPayload() == null ? Map.of() : command.getPayload();
        Object rawId = payload.get("flowId");
        if (!(rawId instanceof Number n)) {
            reply.append("提交审批缺少 flowId。\n");
            return;
        }
        long flowId = n.longValue();
        String actor = payload.get("actor") != null ? payload.get("actor").toString() : "harness";
        EtlFlow flow = flowService.submitForApproval(flowId, actor);
        long projectId = ProjectContextHolder.requireProjectId();
        boolean autoApproved = platformProjectService.isEtlAutoApprove(projectId);
        events.add(ConversationEvent.builder()
                .type("etl_submitted")
                .payload(Map.of(
                        "flowId", flowId,
                        "status", flow.getStatus(),
                        "autoApproved", autoApproved))
                .build());
        reply.append("流程 #").append(flowId).append(" 已提交审批，状态 ").append(flow.getStatus()).append("。\n");
        flywheelEventRecorder.recordEtlLifecycle(sessionId, "submit_approval", true,
                Map.of("flowId", flowId, "autoApproved", autoApproved));
    }

    private void handleRunFull(AgentCommand command, List<ConversationEvent> events, StringBuilder reply) {
        Map<String, Object> payload = command.getPayload() == null ? Map.of() : command.getPayload();
        Object rawId = payload.get("flowId");
        if (!(rawId instanceof Number n)) {
            reply.append("FULL 运行缺少 flowId。\n");
            return;
        }
        long flowId = n.longValue();
        String triggerBy = payload.get("triggerBy") != null ? payload.get("triggerBy").toString() : "harness";
        events.add(ConversationEvent.builder()
                .type("etl_run_started")
                .payload(Map.of("flowId", flowId))
                .build());
        try {
            var job = flowService.runFullForProjectAutoApprove(flowId, triggerBy);
            reply.append("流程 #").append(flowId).append(" 已提交 FULL 运行");
            if (job != null && job.getId() != null) {
                reply.append("（作业 #").append(job.getId()).append("）");
            }
            reply.append("，请在 ETL 作业中查看进度。\n");
        } catch (RuntimeException ex) {
            events.add(ConversationEvent.builder()
                    .type("etl_run_failed")
                    .payload(Map.of("flowId", flowId, "message", ex.getMessage()))
                    .build());
            reply.append("FULL 运行失败：").append(ex.getMessage()).append("\n");
            flywheelEventRecorder.recordEtlLifecycle(null, "run_full", false,
                    Map.of("flowId", flowId, "message", ex.getMessage()));
            return;
        }
        flywheelEventRecorder.recordEtlLifecycle(null, "run_full", true, Map.of("flowId", flowId));
    }
}