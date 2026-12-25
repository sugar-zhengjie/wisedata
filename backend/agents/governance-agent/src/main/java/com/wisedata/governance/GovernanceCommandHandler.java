package com.wisedata.governance;

import com.wisedata.common.agent.AgentCommand;
import com.wisedata.common.agent.AgentCommandTypes;
import com.wisedata.common.enums.AgentType;
import com.wisedata.core.entity.GovApproval;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.governance.GovernanceService;
import com.wisedata.core.governance.MetricPublishApprovalService;
import com.wisedata.core.mapper.SemMetricMapper;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.facade.ConversationEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class GovernanceCommandHandler {

    private final GovernanceService governanceService;
    private final MetricPublishApprovalService metricPublishApprovalService;
    private final SemMetricMapper metricMapper;

    public Optional<AgentResponse> tryHandle(AgentRequest request) {
        if (request.getCommands() == null || request.getCommands().isEmpty()) {
            return Optional.empty();
        }
        for (AgentCommand command : request.getCommands()) {
            if (command.getTargetAgent() != null && command.getTargetAgent() != AgentType.GOVERNANCE) {
                continue;
            }
            return Optional.of(switch (command.getCommandType()) {
                case AgentCommandTypes.GOVERNANCE_VALIDATE -> handleValidate(request);
                case AgentCommandTypes.GOVERNANCE_SUBMIT_METRIC_PUBLISH -> handleMetricPublish(command, request);
                default -> AgentResponse.builder()
                        .replyText("未知治理命令: " + command.getCommandType())
                        .agentUsed(AgentType.GOVERNANCE)
                        .build();
            });
        }
        return Optional.empty();
    }

    private AgentResponse handleValidate(AgentRequest request) {
        var validation = governanceService.validateMetrics();
        int pending = governanceService.pending().size();
        return AgentResponse.builder()
                .replyText("治理校验完成：冲突 " + validation.get("conflictCount") + "，待审批 " + pending)
                .agentUsed(AgentType.GOVERNANCE)
                .events(List.of(ConversationEvent.builder()
                        .type("governance_validated")
                        .payload(validation)
                        .build()))
                .build();
    }

    private AgentResponse handleMetricPublish(AgentCommand command, AgentRequest request) {
        Map<String, Object> payload = command.getPayload() == null ? Map.of() : command.getPayload();
        Object raw = payload.get("metricId");
        if (!(raw instanceof Number n)) {
            return AgentResponse.builder()
                    .replyText("governance.submit_metric_publish 缺少 metricId")
                    .agentUsed(AgentType.GOVERNANCE)
                    .build();
        }
        String actor = payload.get("submittedBy") != null ? payload.get("submittedBy").toString() : "harness";
        Object outcome = metricPublishApprovalService.publishOrSubmit(n.longValue(), actor);
        if (outcome instanceof GovApproval approval) {
            SemMetric metric = metricMapper.selectById(n.longValue());
            String name = metric != null && metric.getName() != null
                    ? metric.getName() : String.valueOf(n.longValue());
            return AgentResponse.builder()
                    .replyText("指标「" + name + "」已提交发布审批 #" + approval.getId())
                    .agentUsed(AgentType.GOVERNANCE)
                    .events(List.of(ConversationEvent.builder()
                            .type("gov_metric_submitted")
                            .payload(Map.of(
                                    "approvalId", approval.getId(),
                                    "metricId", n.longValue(),
                                    "targetType", "sem_metric"))
                            .build()))
                    .build();
        }
        return AgentResponse.builder()
                .replyText("指标已直接发布（项目未开启发布审批）")
                .agentUsed(AgentType.GOVERNANCE)
                .events(List.of(ConversationEvent.builder()
                        .type("gov_metric_published")
                        .payload(Map.of("metricId", n.longValue()))
                        .build()))
                .build();
    }
}