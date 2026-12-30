package com.wisedata.harness.orchestration;

import com.wisedata.common.agent.AgentCommand;
import com.wisedata.common.agent.AgentCommandTypes;
import com.wisedata.common.enums.AgentType;
import com.wisedata.core.analytics.FlywheelEventRecorder;
import com.wisedata.core.config.HarnessProperties;
import com.wisedata.core.project.PlatformProjectService;
import com.wisedata.harness.ask.AskWarehousePreferences;
import com.wisedata.harness.autonomy.HarnessAutonomyPolicy;
import com.wisedata.harness.facade.AgentFacade;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import com.wisedata.harness.session.HarnessSessionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class HarnessAgentChainService {

    private final List<AgentFacade> facades;
    private final HarnessProperties harnessProperties;
    private final HarnessWorkflowCoordinator workflowCoordinator;
    private final HarnessSessionService sessionService;
    private final PlatformProjectService platformProjectService;
    private final FlywheelEventRecorder flywheelEventRecorder;
    private final HarnessAutonomyPolicy harnessAutonomyPolicy;

    /**
     * 在问数（或其它 Agent）返回后，执行响应中的下游 Agent 命令链。
     */
    public AgentResponse maybeChainAfter(AgentRequest originalRequest, AgentResponse primaryResponse) {
        if (!harnessProperties.isAgentChainEnabled() || primaryResponse == null) {
            return primaryResponse;
        }
        String sessionId = originalRequest.getSessionId();
        List<AgentCommand> commands = new ArrayList<>();
        if (primaryResponse.getCommands() != null) {
            commands.addAll(primaryResponse.getCommands());
        }
        commands.addAll(commandsFromEvents(primaryResponse.getEvents()));
        if (commands.isEmpty()) {
            return primaryResponse;
        }
        List<AgentCommand> etlCommands = dedupeEtlChainCommands(commands.stream()
                .filter(c -> c.getTargetAgent() == null || c.getTargetAgent() == AgentType.ETL)
                .toList());
        List<AgentCommand> otherCommands = commands.stream()
                .filter(c -> c.getTargetAgent() != null && c.getTargetAgent() != AgentType.ETL)
                .toList();
        AgentResponse merged = primaryResponse;
        if (!otherCommands.isEmpty()) {
            merged = dispatchOtherAgentCommands(originalRequest, sessionId, otherCommands, merged);
        }
        if (etlCommands.isEmpty()) {
            return merged;
        }
        Map<String, Object> slots = sessionId != null ? sessionService.getSlots(sessionId) : Map.of();
        if (!AskWarehousePreferences.autoCreateWarehouse(slots)) {
            log.info("agent chain skipped ETL (autonomy L0/L1) session={}", sessionId);
            return merged;
        }
        AgentFacade etl = facadeMap().get(AgentType.ETL);
        if (etl == null) {
            log.warn("agent chain skipped: no ETL facade");
            return merged;
        }
        workflowCoordinator.onWarehousePipelineStart(sessionId, "Harness 调度 ETL Agent");
        String correlation = UUID.randomUUID().toString();
        Long flowId = null;
        for (AgentCommand command : etlCommands) {
            AgentCommand effective = command;
            if (AgentCommandTypes.ETL_SUBMIT_APPROVAL.equals(command.getCommandType()) && flowId != null) {
                Map<String, Object> payload = new LinkedHashMap<>(
                        command.getPayload() == null ? Map.of() : command.getPayload());
                payload.putIfAbsent("flowId", flowId);
                effective = AgentCommand.builder()
                        .targetAgent(AgentType.ETL)
                        .commandType(command.getCommandType())
                        .payload(payload)
                        .correlationId(correlation)
                        .build();
            }
            if (AgentCommandTypes.ETL_RUN_FULL.equals(command.getCommandType()) && flowId != null) {
                Map<String, Object> payload = new LinkedHashMap<>(
                        command.getPayload() == null ? Map.of() : command.getPayload());
                payload.putIfAbsent("flowId", flowId);
                effective = AgentCommand.builder()
                        .targetAgent(AgentType.ETL)
                        .commandType(command.getCommandType())
                        .payload(payload)
                        .correlationId(correlation)
                        .build();
            }
            AgentRequest etlReq = originalRequest.toBuilder()
                    .userMessage("")
                    .hintedAgent(AgentType.ETL)
                    .commands(List.of(effective))
                    .build();
            try {
                AgentResponse etlResp = etl.handle(etlReq);
                flywheelEventRecorder.recordAgentChain(sessionId, effective.getCommandType(),
                        AgentType.ETL.name(), true, null);
                workflowCoordinator.onEtlAgentResponse(sessionId, etlResp);
                merged = WarehouseEtlFailureEvents.dropFailureIfDraftSucceeded(
                        mergeResponses(merged, etlResp));
                flowId = extractFlowId(etlResp, flowId);
                if (AgentCommandTypes.ETL_MATERIALIZE_DRAFT.equals(effective.getCommandType()) && flowId != null) {
                    boolean autoApprove = platformProjectService.isEtlAutoApprove(
                            com.wisedata.common.context.ProjectContextHolder.requireProjectId());
                    AgentCommand submit = AgentCommand.builder()
                            .targetAgent(AgentType.ETL)
                            .commandType(AgentCommandTypes.ETL_SUBMIT_APPROVAL)
                            .payload(Map.of("flowId", flowId, "actor", "harness-chain"))
                            .correlationId(correlation)
                            .build();
                    etlResp = etl.handle(originalRequest.toBuilder()
                            .hintedAgent(AgentType.ETL)
                            .commands(List.of(submit))
                            .userMessage("")
                            .build());
                    workflowCoordinator.onEtlAgentResponse(sessionId, etlResp);
                    merged = mergeResponses(merged, etlResp);
                    boolean mayRunFull = harnessAutonomyPolicy.allowsEtlJobRun(slots);
                    if (autoApprove && mayRunFull) {
                        AgentCommand run = AgentCommand.builder()
                                .targetAgent(AgentType.ETL)
                                .commandType(AgentCommandTypes.ETL_RUN_FULL)
                                .payload(Map.of("flowId", flowId, "triggerBy", "harness-auto-approve"))
                                .correlationId(correlation)
                                .build();
                        etlResp = etl.handle(originalRequest.toBuilder()
                                .hintedAgent(AgentType.ETL)
                                .commands(List.of(run))
                                .userMessage("")
                                .build());
                        workflowCoordinator.onEtlAgentResponse(sessionId, etlResp);
                        merged = mergeResponses(merged, etlResp);
                    } else if (autoApprove && !mayRunFull) {
                        log.info("agent chain skipped ETL_RUN_FULL (autonomy L2, need L3) session={}", sessionId);
                    }
                    break;
                }
            } catch (RuntimeException ex) {
                flywheelEventRecorder.recordAgentChain(sessionId, effective.getCommandType(),
                        AgentType.ETL.name(), false, ex.getMessage());
                log.error("agent chain ETL command {} failed session={}: {}",
                        effective.getCommandType(), sessionId, ex.getMessage(), ex);
                merged = WarehouseEtlFailureEvents.mergeFailure(merged, effective.getCommandType(), ex);
                workflowCoordinator.onEtlAgentResponse(sessionId, merged);
            }
        }
        return WarehouseEtlFailureEvents.dropFailureIfDraftSucceeded(merged);
    }

    /** Graph 路径常同时带 {@code response.commands} 与 {@code warehouse_etl_command} 事件，避免 materialize 跑两次。 */
    private static List<AgentCommand> dedupeEtlChainCommands(List<AgentCommand> commands) {
        if (commands == null || commands.size() <= 1) {
            return commands == null ? List.of() : commands;
        }
        List<AgentCommand> out = new ArrayList<>();
        boolean materialize = false;
        boolean submit = false;
        boolean runFull = false;
        for (AgentCommand c : commands) {
            String type = c.getCommandType();
            if (AgentCommandTypes.ETL_MATERIALIZE_DRAFT.equals(type)) {
                if (materialize) {
                    continue;
                }
                materialize = true;
            } else if (AgentCommandTypes.ETL_SUBMIT_APPROVAL.equals(type)) {
                if (submit) {
                    continue;
                }
                submit = true;
            } else if (AgentCommandTypes.ETL_RUN_FULL.equals(type)) {
                if (runFull) {
                    continue;
                }
                runFull = true;
            }
            out.add(c);
        }
        return out;
    }

    private AgentResponse dispatchOtherAgentCommands(AgentRequest originalRequest, String sessionId,
                                                     List<AgentCommand> commands, AgentResponse merged) {
        for (AgentCommand command : commands) {
            AgentType target = command.getTargetAgent();
            if (target == null) {
                continue;
            }
            AgentFacade facade = facadeMap().get(target);
            if (facade == null) {
                log.warn("agent chain skipped: no facade for {}", target);
                continue;
            }
            AgentRequest req = originalRequest.toBuilder()
                    .hintedAgent(target)
                    .commands(List.of(command))
                    .userMessage("")
                    .build();
            try {
                AgentResponse step = facade.handle(req);
                if (target == AgentType.GOVERNANCE) {
                    workflowCoordinator.onGovernanceAgentResponse(sessionId, step);
                } else if (target == AgentType.CATALOG) {
                    workflowCoordinator.onPrimaryAgentResponse(sessionId, step);
                }
                merged = mergeResponses(merged, step);
                flywheelEventRecorder.recordAgentChain(sessionId, command.getCommandType(),
                        target.name(), true, step.getReplyText());
            } catch (RuntimeException ex) {
                flywheelEventRecorder.recordAgentChain(sessionId, command.getCommandType(),
                        target.name(), false, ex.getMessage());
                log.error("agent chain {} command {} failed: {}", target, command.getCommandType(), ex.getMessage(), ex);
            }
        }
        return merged;
    }

    private static List<AgentCommand> commandsFromEvents(List<ConversationEvent> events) {
        if (events == null) {
            return List.of();
        }
        List<AgentCommand> out = new ArrayList<>();
        for (ConversationEvent e : events) {
            if (e == null || !"warehouse_etl_command".equals(e.getType())) {
                continue;
            }
            Object raw = e.getPayload() == null ? null : e.getPayload().get("commands");
            if (raw instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof AgentCommand cmd) {
                        out.add(cmd);
                    }
                }
            }
        }
        return out;
    }

    private static Long extractFlowId(AgentResponse etlResp, Long current) {
        if (etlResp == null || etlResp.getEvents() == null) {
            return current;
        }
        for (ConversationEvent e : etlResp.getEvents()) {
            if ("etl_draft_created".equals(e.getType()) && e.getPayload() != null) {
                Object id = e.getPayload().get("flowId");
                if (id instanceof Number n) {
                    return n.longValue();
                }
            }
        }
        return current;
    }

    private static AgentResponse mergeResponses(AgentResponse base, AgentResponse extra) {
        if (extra == null) {
            return base;
        }
        List<ConversationEvent> events = new ArrayList<>();
        if (base.getEvents() != null) {
            events.addAll(base.getEvents());
        }
        if (extra.getEvents() != null) {
            events.addAll(extra.getEvents());
        }
        String reply = base.getReplyText();
        if (StringUtils.hasText(extra.getReplyText())) {
            reply = (reply == null ? "" : reply + "\n\n") + extra.getReplyText();
        }
        return AgentResponse.builder()
                .replyText(reply)
                .agentUsed(base.getAgentUsed())
                .events(events)
                .uiHints(base.getUiHints())
                .commands(base.getCommands())
                .build();
    }

    private Map<AgentType, AgentFacade> facadeMap() {
        return facades.stream().collect(Collectors.toMap(AgentFacade::agentType, Function.identity(), (a, b) -> a));
    }
}