package com.wisedata.etl.flow;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.auth.ProjectPermission;
import com.wisedata.common.enums.EtlNodeType;
import com.wisedata.core.auth.ProjectAuthorizationService;
import com.wisedata.core.entity.ConversationMessage;
import com.wisedata.core.entity.EtlFlow;
import com.wisedata.core.entity.EtlFlowNode;
import com.wisedata.core.entity.ConversationSession;
import com.wisedata.core.entity.EtlFlowEdge;
import com.wisedata.core.mapper.EtlFlowMapper;
import com.wisedata.core.warehouse.WarehouseReuseService;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.etl.flow.dto.EtlAiDraftRequest;
import com.wisedata.etl.flow.dto.EtlAiDraftResponse;
import com.wisedata.etl.flow.dto.EtlFlowChatRequest;
import com.wisedata.etl.flow.dto.FlowDetailResponse;
import com.wisedata.etl.flow.dto.EtlFlowDraftSpec;
import com.wisedata.etl.flow.dto.FlowSaveRequest;
import com.wisedata.etl.flow.dto.FlowNodeRequest;
import com.wisedata.etl.planning.EtlFlowPlannerAgent;
import com.wisedata.etl.flow.EtlNodeConfigNormalizer;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.common.observability.StepTimings;
import com.wisedata.core.knowledge.RagRequestContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class EtlFlowAiService {

    private final WarehouseReuseService warehouseReuseService;
    private final EtlFlowGraphMaterializer graphMaterializer;
    private final FlowService flowService;
    private final EtlFlowMapper flowMapper;
    private final HarnessSessionService harnessSessionService;
    private final ObjectMapper objectMapper;
    private final ProjectAuthorizationService projectAuthorizationService;
    private final EtlFlowPlanningMessageService etlFlowPlanningMessageService;
    private final EtlFlowGraphPostProcessor graphPostProcessor;

    public EtlAiDraftResponse draftFromAi(EtlAiDraftRequest request) {
        projectAuthorizationService.assertPermission(ProjectPermission.ETL_WRITE);
        String message = request.getMessage() != null ? request.getMessage().trim() : "";
        boolean replaceGraph = Boolean.TRUE.equals(request.getReplaceGraph());
        String trace = replaceGraph ? "etl-ai-regen" : "etl-ai-draft";
        long totalStart = StepTimings.start();
        RagRequestContext.setSkipLlmRerank(true);
        WarehouseBuildPlan plan;
        EtlFlowPlannerAgent.PlannerResult planned;
        EtlFlow existingFlow = request.getFlowId() != null ? flowMapper.selectById(request.getFlowId()) : null;
        try {
            FlowSaveRequest current = null;
            if (request.getFlowId() != null && !replaceGraph) {
                long loadFlow = StepTimings.start();
                FlowDetailResponse detail = flowService.getFlow(request.getFlowId());
                current = toSaveRequest(detail);
                StepTimings.logStep(log, trace, "load_existing_flow", loadFlow);
            }
            long s = StepTimings.start();
            EtlFlowDraftSpec spec = EtlFlowDraftSpec.builder()
                    .userMessage(message)
                    .ragSearchQuery(request.getRagSearchQuery())
                    .plan(request.getPlan())
                    .datasetIds(request.getDatasetIds())
                    .flowName(request.getName() != null ? request.getName()
                            : (existingFlow != null ? existingFlow.getName() : null))
                    .currentGraph(current)
                    .replaceGraph(replaceGraph)
                    .sourceSessionKey(existingFlow != null ? existingFlow.getSourceSessionKey() : null)
                    .traceId(trace)
                    .build();
            planned = graphMaterializer.planGraph(spec);
            plan = graphMaterializer.resolvePlan(spec);
            StepTimings.logStep(log, trace, "planner_graph", s,
                    "nodes=" + (planned.graph().getNodes() != null ? planned.graph().getNodes().size() : 0));
        } finally {
            RagRequestContext.clear();
        }
        graphMaterializer.applyInputDatasetRefs(
                planned.graph(), graphMaterializer.effectiveDatasetIds(
                        EtlFlowDraftSpec.builder().userMessage(message).datasetIds(request.getDatasetIds()).plan(plan).build(),
                        plan),
                plan);
        planned.graph().setName(request.getName() != null ? request.getName() : planned.graph().getName());
        if (request.getFlowId() != null) {
            planned.graph().setId(request.getFlowId());
        }
        if (existingFlow != null && StringUtils.hasText(existingFlow.getSourceSessionKey())) {
            planned.graph().setSourceSessionKey(existingFlow.getSourceSessionKey());
        }
        EtlNodeConfigNormalizer.applyDefaults(planned.graph());
        graphPostProcessor.polish(planned.graph());
        planned.graph().setAiReplaceGraph(replaceGraph);
        planned.graph().setLastPlanningMessage(message);
        long saveStart = StepTimings.start();
        EtlFlow saved = flowService.saveFlow(planned.graph(), replaceGraph);
        etlFlowPlanningMessageService.persist(saved.getId(), message);
        StepTimings.logStep(log, trace, "save_flow", saveStart, "flowId=" + saved.getId());
        long sessionStart = StepTimings.start();
        String sessionKey = ensureChatSession(saved, plan, request.getDatasetIds());
        StepTimings.logStep(log, trace, "ensure_session", sessionStart);
        StepTimings.logStep(log, trace, "draft_complete", totalStart, "flowId=" + saved.getId());
        return EtlAiDraftResponse.builder()
                .flow(saved)
                .conversationSessionKey(sessionKey)
                .warnings(planned.warnings())
                .clarifyHint(planned.clarifyHint())
                .draftGraph(planned.graph())
                .build();
    }

    @Transactional
    public EtlAiDraftResponse chat(Long flowId, EtlFlowChatRequest request) {
        projectAuthorizationService.assertPermission(ProjectPermission.ETL_WRITE);
        EtlFlow flow = flowMapper.selectById(flowId);
        if (flow == null) {
            throw new com.wisedata.common.exception.BizException("flow not found");
        }
        String sessionKey = flow.getChatSessionKey();
        if (!StringUtils.hasText(sessionKey)) {
            sessionKey = ensureChatSession(flow, warehouseReuseService.plan(""), null);
        }
        String message = request.getMessage() != null ? request.getMessage().trim() : "";
        harnessSessionService.appendMessage(sessionKey, "user", message, "etl_flow", null);
        etlFlowPlanningMessageService.persist(flowId, message);
        FlowDetailResponse detail = flowService.getFlow(flowId);
        EtlFlowDraftSpec spec = EtlFlowDraftSpec.builder()
                .userMessage(message)
                .currentGraph(toSaveRequest(detail))
                .flowName(flow.getName())
                .build();
        EtlFlowPlannerAgent.PlannerResult planned = graphMaterializer.planGraph(spec);
        WarehouseBuildPlan plan = graphMaterializer.resolvePlan(spec);
        graphMaterializer.applyInputDatasetRefs(
                planned.graph(), graphMaterializer.effectiveDatasetIds(spec, plan), plan);
        planned.graph().setId(flowId);
        String assistant = "已生成流程草案，共 " + planned.graph().getNodes().size() + " 个节点。请在画布侧栏点击「应用 AI 建议」写入。";
        harnessSessionService.appendMessage(sessionKey, "assistant", assistant, "etl_flow",
                writeDraftEvents(planned.graph()));
        harnessSessionService.mergeSlots(sessionKey, Map.of(
                "flowId", flowId,
                "planAction", plan.getAction(),
                "lastDraft", planned.graph()));
        return EtlAiDraftResponse.builder()
                .flow(flow)
                .conversationSessionKey(sessionKey)
                .warnings(planned.warnings())
                .clarifyHint(planned.clarifyHint())
                .draftGraph(planned.graph())
                .build();
    }

    /**
     * 重新生成整条 AI 流程（保留 flowId、输入数据集绑定），并写回数据库。
     */
    public EtlAiDraftResponse regenerateFlow(Long flowId, String message) {
        projectAuthorizationService.assertPermission(ProjectPermission.ETL_WRITE);
        FlowDetailResponse detail = flowService.getFlow(flowId);
        List<Long> datasetIds = collectInputDatasetIds(detail);
        String msg = StringUtils.hasText(message) ? message.trim()
                : "请从零重新生成整条 ETL 清洗 DAG（全量替换，非增量改节点）。每个加工节点须 output nodeConfigJson（executionMode=STRUCTURED）。";
        EtlAiDraftRequest req = new EtlAiDraftRequest();
        req.setFlowId(flowId);
        req.setReplaceGraph(true);
        req.setMessage(msg);
        req.setName(detail.getName());
        req.setDatasetIds(datasetIds);
        return draftFromAi(req);
    }

    /**
     * 仅重新生成单个节点的 prompt + nodeConfigJson，其它节点与连线保持不变（返回草案，不落库）。
     */
    public EtlAiDraftResponse regenerateNode(Long flowId, String nodeKey, String hint) {
        projectAuthorizationService.assertPermission(ProjectPermission.ETL_WRITE);
        FlowDetailResponse detail = flowService.getFlow(flowId);
        EtlFlowNode target = detail.getNodes().stream()
                .filter(n -> nodeKey.equals(n.getNodeKey()))
                .findFirst()
                .orElseThrow(() -> new com.wisedata.common.exception.BizException("节点不存在: " + nodeKey));
        if (!EtlNodeType.from(target.getNodeType()).isTransform()) {
            throw new com.wisedata.common.exception.BizException("仅支持重新生成加工节点");
        }
        String msg = StringUtils.hasText(hint) ? hint.trim()
                : "仅重新生成节点「" + label(target) + "」(key=" + nodeKey
                + ") 的 nodeConfigJson 与补充说明，类型保持 " + target.getNodeType()
                + "；其它节点键、连线、输入输出节点均不得改动。";
        EtlFlowDraftSpec spec = EtlFlowDraftSpec.builder()
                .userMessage(msg)
                .currentGraph(toSaveRequest(detail))
                .flowName(detail.getName())
                .datasetIds(collectInputDatasetIds(detail))
                .traceId("etl-regen-node-" + nodeKey)
                .build();
        EtlFlowPlannerAgent.PlannerResult planned = graphMaterializer.planGraph(spec);
        FlowSaveRequest merged = mergeRegeneratedNode(toSaveRequest(detail), planned.graph(), nodeKey);
        graphPostProcessor.polish(merged);
        EtlFlow flow = flowMapper.selectById(flowId);
        return EtlAiDraftResponse.builder()
                .flow(flow)
                .conversationSessionKey(flow != null ? flow.getChatSessionKey() : null)
                .warnings(planned.warnings())
                .clarifyHint(planned.clarifyHint())
                .draftGraph(merged)
                .build();
    }

    private static String label(EtlFlowNode n) {
        return StringUtils.hasText(n.getNodeName()) ? n.getNodeName() : n.getNodeKey();
    }

    private FlowSaveRequest mergeRegeneratedNode(FlowSaveRequest current, FlowSaveRequest planned, String nodeKey) {
        if (planned.getNodes() == null) {
            throw new com.wisedata.common.exception.BizException("AI 未返回节点列表");
        }
        FlowNodeRequest replacement = planned.getNodes().stream()
                .filter(n -> nodeKey.equals(n.getNodeKey()))
                .findFirst()
                .orElse(null);
        if (replacement == null && planned.getNodes().size() == 1) {
            replacement = planned.getNodes().getFirst();
        }
        if (replacement == null) {
            throw new com.wisedata.common.exception.BizException(
                    "AI 未返回 key=" + nodeKey + " 的节点，请补充说明后重试");
        }
        List<FlowNodeRequest> nodes = new ArrayList<>();
        for (FlowNodeRequest n : current.getNodes()) {
            if (!nodeKey.equals(n.getNodeKey())) {
                nodes.add(n);
                continue;
            }
            n.setPrompt(replacement.getPrompt());
            n.setNodeConfigJson(replacement.getNodeConfigJson());
            if (StringUtils.hasText(replacement.getNodeType())) {
                n.setNodeType(replacement.getNodeType());
            }
            nodes.add(n);
        }
        current.setNodes(nodes);
        return current;
    }

    private List<Long> collectInputDatasetIds(FlowDetailResponse detail) {
        if (detail.getNodes() == null) {
            return List.of();
        }
        List<Long> ids = new ArrayList<>();
        for (EtlFlowNode n : detail.getNodes()) {
            if (!EtlNodeType.INPUT.name().equalsIgnoreCase(n.getNodeType())) {
                continue;
            }
            ids.addAll(parseDatasetRefs(n.getInputDatasetRefs()));
        }
        return ids;
    }

    private List<Long> parseDatasetRefs(String json) {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new com.fasterxml.jackson.core.type.TypeReference<>() {});
        } catch (Exception e) {
            return List.of();
        }
    }

    public List<ConversationMessage> listChatMessages(Long flowId) {
        EtlFlow flow = flowMapper.selectById(flowId);
        if (flow == null || !StringUtils.hasText(flow.getChatSessionKey())) {
            return List.of();
        }
        return harnessSessionService.listMessages(flow.getChatSessionKey());
    }

    private String ensureChatSession(EtlFlow flow, WarehouseBuildPlan plan, List<Long> datasetIds) {
        if (StringUtils.hasText(flow.getChatSessionKey())) {
            return flow.getChatSessionKey();
        }
        ConversationSession session = harnessSessionService.createSession("etl-flow");
        flow.setChatSessionKey(session.getSessionKey());
        flow.setUpdatedAt(LocalDateTime.now());
        flowMapper.updateById(flow);
        harnessSessionService.mergeSlots(session.getSessionKey(), Map.of(
                "flowId", flow.getId(),
                "planAction", plan != null ? plan.getAction() : "",
                "selectedDatasetIds", datasetIds != null ? datasetIds : List.of()));
        return session.getSessionKey();
    }

    private FlowSaveRequest toSaveRequest(FlowDetailResponse detail) {
        FlowSaveRequest req = new FlowSaveRequest();
        req.setId(detail.getId());
        req.setName(detail.getName());
        req.setDescription(detail.getDescription());
        if (detail.getNodes() != null) {
            req.setNodes(detail.getNodes().stream().map(this::toNodeRequest).toList());
        }
        if (detail.getEdges() != null) {
            req.setEdges(detail.getEdges().stream().map(this::toEdgeRequest).toList());
        }
        return req;
    }

    private FlowNodeRequest toNodeRequest(EtlFlowNode n) {
        FlowNodeRequest r = new FlowNodeRequest();
        r.setId(n.getId());
        r.setNodeKey(n.getNodeKey());
        r.setNodeName(n.getNodeName());
        r.setNodeType(n.getNodeType());
        r.setPositionX(n.getPositionX());
        r.setPositionY(n.getPositionY());
        r.setInputDatasetRefs(n.getInputDatasetRefs());
        r.setPrompt(n.getPrompt());
        r.setNodeConfigJson(n.getNodeConfigJson());
        r.setTemplateId(n.getTemplateId());
        r.setTargetLayer(n.getTargetLayer());
        r.setOutputDatasetCode(n.getOutputDatasetCode());
        return r;
    }

    private com.wisedata.etl.flow.dto.FlowEdgeRequest toEdgeRequest(EtlFlowEdge e) {
        com.wisedata.etl.flow.dto.FlowEdgeRequest r = new com.wisedata.etl.flow.dto.FlowEdgeRequest();
        r.setFromNodeKey(e.getFromNodeKey());
        r.setToNodeKey(e.getToNodeKey());
        return r;
    }

    private String writeDraftEvents(FlowSaveRequest graph) {
        try {
            return objectMapper.writeValueAsString(Map.of("type", "etl_flow_draft", "graph", graph));
        } catch (Exception e) {
            return null;
        }
    }
}