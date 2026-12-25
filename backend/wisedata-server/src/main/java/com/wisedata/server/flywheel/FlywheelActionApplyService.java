package com.wisedata.server.flywheel;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.agent.AgentCommand;
import com.wisedata.common.agent.AgentCommandTypes;
import com.wisedata.common.enums.AgentType;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.analytics.FlywheelInsightService;
import com.wisedata.core.entity.AnalyticsAskEvent;
import com.wisedata.core.entity.BizKnowledgeTerm;
import com.wisedata.core.entity.FlywheelActionLog;
import com.wisedata.core.entity.FlywheelInsight;
import com.wisedata.core.flywheel.FlywheelActionType;
import com.wisedata.core.flywheel.FlywheelSuggestedAction;
import com.wisedata.core.governance.FlywheelGoldenRegressionTrigger;
import com.wisedata.core.knowledge.BusinessKnowledgeService;
import com.wisedata.core.mapper.AnalyticsAskEventMapper;
import com.wisedata.core.mapper.BizKnowledgeTermMapper;
import com.wisedata.core.mapper.FlywheelActionLogMapper;
import com.wisedata.core.warehouse.WarehouseBuildPlanService;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.harness.eval.HarnessEvalGoldenService;
import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;
import com.wisedata.harness.orchestration.OrchestratorService;
import com.wisedata.harness.orchestration.WarehouseEtlCommandFactory;
import com.wisedata.harness.session.HarnessSessionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class FlywheelActionApplyService {

    private final FlywheelInsightService insightService;
    private final FlywheelActionLogMapper actionLogMapper;
    private final ObjectMapper objectMapper;
    private final BizKnowledgeTermMapper termMapper;
    private final BusinessKnowledgeService businessKnowledgeService;
    private final AnalyticsAskEventMapper askEventMapper;
    private final HarnessSessionService sessionService;
    private final WarehouseBuildPlanService warehouseBuildPlanService;
    private final OrchestratorService orchestratorService;
    private final ObjectProvider<FlywheelGoldenRegressionTrigger> goldenRegressionTrigger;
    private final HarnessEvalGoldenService harnessEvalGoldenService;

    public FlywheelInsight apply(long insightId, String triggerBy) {
        FlywheelInsight insight = insightService.get(insightId);
        if (!"OPEN".equals(insight.getStatus())) {
            insightService.markActionResult(insightId, FlywheelInsightService.ACTION_SKIPPED, "insight not open", null);
            return insightService.get(insightId);
        }
        FlywheelSuggestedAction action = insightService.parseAction(insight);
        if (action == null || action.getActionType() == null) {
            insightService.markActionResult(insightId, FlywheelInsightService.ACTION_SKIPPED, "no action", null);
            return insightService.get(insightId);
        }
        String summary;
        try {
            summary = switch (action.getActionType()) {
                case TERM_DRAFT -> applyTermDraft(insight, action);
                case WAREHOUSE_ETL_COMMAND -> applyWarehouseEtl(insight, action, triggerBy);
                case GOVERNANCE_VALIDATE -> applyGovernanceValidate(insight, action, triggerBy);
                case GOLDEN_RERUN -> applyGoldenRerun(insight, action, triggerBy);
                case PROMOTE_VERIFIED_GOLDEN -> applyVerifiedPromote(insight, action);
            };
            insightService.markActionResult(insightId, FlywheelInsightService.ACTION_APPLIED, null, summary);
        } catch (Exception ex) {
            log.warn("flywheel action failed insight={}: {}", insightId, ex.getMessage());
            insightService.markActionResult(insightId, FlywheelInsightService.ACTION_FAILED, ex.getMessage(), null);
            summary = ex.getMessage();
        }
        writeLog(insight, action.getActionType().name(), action, summary, triggerBy);
        return insightService.get(insightId);
    }

    private String applyTermDraft(FlywheelInsight insight, FlywheelSuggestedAction action) {
        String ref = insight.getRefKey();
        if (ref != null && ref.startsWith("hash:")) {
            String hash = ref.substring("hash:".length());
            long exists = termMapper.selectCount(new LambdaQueryWrapper<BizKnowledgeTerm>()
                    .eq(BizKnowledgeTerm::getProjectId, insight.getProjectId())
                    .like(BizKnowledgeTerm::getDefinition, hash));
            if (exists > 0) {
                return "term draft already exists for ref";
            }
        }
        String sample = action.getSampleQuestion();
        if (!StringUtils.hasText(sample)) {
            sample = "术语待补全（飞轮 #" + insight.getId() + "）";
        }
        String termLabel = sample.length() > 64 ? sample.substring(0, 64) : sample;
        BizKnowledgeTerm term = new BizKnowledgeTerm();
        term.setProjectId(insight.getProjectId());
        term.setTerm(termLabel);
        term.setDefinition("[飞轮草稿] " + sample + " — 请人工补全定义与映射。ref=" + insight.getRefKey());
        term.setTargetType("METRIC");
        term.setAgentId("flywheel-auto");
        term.setEnabled(false);
        term.setPriority(0);
        term.setCreatedAt(LocalDateTime.now());
        term.setUpdatedAt(LocalDateTime.now());
        termMapper.insert(term);
        businessKnowledgeService.reindexOne(term);
        return "created term draft #" + term.getId();
    }

    private String applyWarehouseEtl(FlywheelInsight insight, FlywheelSuggestedAction action, String triggerBy) {
        String sessionId = action.getSessionKey();
        if (!StringUtils.hasText(sessionId)) {
            throw new IllegalStateException("missing session for warehouse ETL");
        }
        Map<String, Object> slots = sessionService.getSlots(sessionId);
        Object pending = slots.get("plannerPendingQuestion");
        String question = pending != null ? pending.toString() : null;
        if (!StringUtils.hasText(question)) {
            throw new IllegalStateException("no plannerPendingQuestion in session");
        }
        if (!Boolean.TRUE.equals(slots.get("askAutoCreateWarehouse"))) {
            throw new IllegalStateException("askAutoCreateWarehouse not enabled for session");
        }
        WarehouseBuildPlan plan = warehouseBuildPlanService.planForQuestion(question, question);
        List<AgentCommand> commands = WarehouseEtlCommandFactory.materializeDraft(plan, question, action.getDatasetId());
        Map<String, Object> constraints = new HashMap<>();
        constraints.put("flywheelAction", true);
        constraints.put("loopWake", true);
        AgentRequest request = AgentRequest.builder()
                .sessionId(sessionId)
                .userMessage("")
                .triggerBy(triggerBy)
                .constraints(constraints)
                .commands(commands)
                .hintedAgent(AgentType.ETL)
                .build();
        AgentResponse response = orchestratorService.dispatch(request);
        return response.getReplyText() == null ? "dispatched warehouse ETL" : response.getReplyText();
    }

    private String applyGovernanceValidate(FlywheelInsight insight, FlywheelSuggestedAction action, String triggerBy) {
        Map<String, Object> payload = new HashMap<>();
        if (action.getDatasetId() != null) {
            payload.put("datasetId", action.getDatasetId());
        }
        AgentCommand cmd = AgentCommand.builder()
                .targetAgent(AgentType.GOVERNANCE)
                .commandType(AgentCommandTypes.GOVERNANCE_VALIDATE)
                .payload(payload)
                .correlationId(UUID.randomUUID().toString())
                .build();
        String sessionId = action.getSessionKey() != null ? action.getSessionKey() : "flywheel-" + insight.getId();
        AgentRequest request = AgentRequest.builder()
                .sessionId(sessionId)
                .userMessage("")
                .triggerBy(triggerBy)
                .constraints(Map.of("flywheelAction", true))
                .commands(List.of(cmd))
                .hintedAgent(AgentType.GOVERNANCE)
                .build();
        AgentResponse response = orchestratorService.dispatch(request);
        return response.getReplyText() == null ? "governance validate dispatched" : response.getReplyText();
    }

    private String applyGoldenRerun(FlywheelInsight insight, FlywheelSuggestedAction action, String triggerBy) {
        FlywheelGoldenRegressionTrigger trigger = goldenRegressionTrigger.getIfAvailable();
        if (trigger == null) {
            throw new IllegalStateException("golden regression trigger not available");
        }
        Long approvalId = action.getApprovalId();
        trigger.enqueueProjectEval(insight.getProjectId(), "flywheel_insight", insight.getId(), triggerBy);
        return "enqueued golden eval" + (approvalId != null ? " approval=" + approvalId : "");
    }

    private String applyVerifiedPromote(FlywheelInsight insight, FlywheelSuggestedAction action) {
        String verifiedKey = action.getPayload() != null ? String.valueOf(action.getPayload().get("verifiedKey")) : null;
        if (!StringUtils.hasText(verifiedKey)) {
            throw new IllegalStateException("missing verifiedKey");
        }
        AnalyticsAskEvent hit = askEventMapper.selectOne(new LambdaQueryWrapper<AnalyticsAskEvent>()
                .eq(AnalyticsAskEvent::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(AnalyticsAskEvent::getVerifiedMatch, verifiedKey)
                .orderByDesc(AnalyticsAskEvent::getId)
                .last("LIMIT 1"));
        if (hit == null || hit.getDslJson() == null) {
            throw new IllegalStateException("no ask event with DSL for verified key");
        }
        harnessEvalGoldenService.createFromVerifiedPayload(verifiedKey, hit.getDslJson());
        return "promoted verified key " + verifiedKey;
    }

    private void writeLog(FlywheelInsight insight, String actionType, FlywheelSuggestedAction action, String summary,
                          String triggerBy) {
        FlywheelActionLog logRow = new FlywheelActionLog();
        logRow.setProjectId(insight.getProjectId());
        logRow.setInsightId(insight.getId());
        logRow.setActionType(actionType);
        try {
            logRow.setRequestJson(objectMapper.writeValueAsString(action));
        } catch (Exception ignored) {
        }
        logRow.setResponseSummary(summary != null && summary.length() > 1000 ? summary.substring(0, 1000) : summary);
        logRow.setTriggerBy(triggerBy);
        logRow.setCreatedAt(LocalDateTime.now());
        actionLogMapper.insert(logRow);
    }
}