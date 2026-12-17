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
import com.wisedata.etl.flow.dto.FlowSaveRequest;
import com.wisedata.etl.flow.dto.FlowNodeRequest;
import com.wisedata.etl.planning.EtlFlowPlannerAgent;
import com.wisedata.etl.planning.EtlPlanningContext;
import com.wisedata.etl.planning.EtlPlanningContextBuilder;
import com.wisedata.harness.session.HarnessSessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class EtlFlowAiService {

    private final WarehouseReuseService warehouseReuseService;
    private final EtlPlanningContextBuilder planningContextBuilder;
    private final EtlFlowPlannerAgent flowPlannerAgent;
    private final FlowService flowService;
    private final EtlFlowMapper flowMapper;
    private final HarnessSessionService harnessSessionService;
    private final ObjectMapper objectMapper;
    private final ProjectAuthorizationService projectAuthorizationService;

    @Transactional
    public EtlAiDraftResponse draftFromAi(EtlAiDraftRequest request) {
        projectAuthorizationService.assertPermission(ProjectPermission.ETL_WRITE);
        String message = request.getMessage() != null ? request.getMessage().trim() : "";
        WarehouseBuildPlan plan = warehouseReuseService.plan(message);
        EtlPlanningContext ctx = planningContextBuilder.build(message, request.getDatasetIds());
        FlowSaveRequest current = null;
        if (request.getFlowId() != null) {
            FlowDetailResponse detail = flowService.getFlow(request.getFlowId());
            current = toSaveRequest(detail);
        }
        EtlFlowPlannerAgent.PlannerResult planned = flowPlannerAgent.draftGraph(
                message, plan, ctx, current, request.getName());
        applyInputDatasetRefs(planned.graph(), request.getDatasetIds(), plan);
        planned.graph().setName(request.getName() != null ? request.getName() : planned.graph().getName());
        if (request.getFlowId() != null) {
            planned.graph().setId(request.getFlowId());
        }
        EtlFlow saved = flowService.saveFlow(planned.graph());
        String sessionKey = ensureChatSession(saved, plan, request.getDatasetIds());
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
        WarehouseBuildPlan plan = warehouseReuseService.plan(message);
        EtlPlanningContext ctx = planningContextBuilder.build(message, null);
        FlowDetailResponse detail = flowService.getFlow(flowId);
        EtlFlowPlannerAgent.PlannerResult planned = flowPlannerAgent.draftGraph(
                message, plan, ctx, toSaveRequest(detail), flow.getName());
        applyInputDatasetRefs(planned.graph(), null, plan);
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

    private void applyInputDatasetRefs(FlowSaveRequest graph, List<Long> datasetIds, WarehouseBuildPlan plan) {
        if (graph.getNodes() == null) {
            return;
        }
        String refs;
        if (datasetIds != null && !datasetIds.isEmpty()) {
            refs = toRefsJson(datasetIds);
        } else if (plan.getStartDatasetId() != null) {
            refs = "[" + plan.getStartDatasetId() + "]";
        } else {
            refs = "[]";
        }
        for (FlowNodeRequest n : graph.getNodes()) {
            if (EtlNodeType.INPUT.name().equalsIgnoreCase(n.getNodeType())) {
                if (!StringUtils.hasText(n.getInputDatasetRefs()) || "[]".equals(n.getInputDatasetRefs())) {
                    n.setInputDatasetRefs(refs);
                }
            }
        }
    }

    private String toRefsJson(List<Long> ids) {
        try {
            return objectMapper.writeValueAsString(ids);
        } catch (Exception e) {
            return "[]";
        }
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