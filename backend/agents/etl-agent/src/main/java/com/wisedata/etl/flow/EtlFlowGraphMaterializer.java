package com.wisedata.etl.flow;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.enums.EtlNodeType;
import com.wisedata.core.entity.EtlFlow;
import com.wisedata.core.warehouse.WarehouseBuildPlanService;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.etl.flow.dto.EtlFlowDraftSpec;
import com.wisedata.etl.flow.dto.FlowNodeRequest;
import com.wisedata.etl.flow.dto.FlowSaveRequest;
import com.wisedata.etl.planning.EtlFlowPlannerAgent;
import com.wisedata.etl.planning.EtlPlanningContextBuilder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 问数建仓与 ETL AI 规划唯一的 DAG 生成入口（LLM 构图 + nodeConfigJson）。
 * <p>
 * 两路流程图一致的条件：{@link EtlFlowDraftSpec} 解析后 fingerprint 相同（同一 userMessage、同一 WarehouseBuildPlan、同一 effectiveDatasetIds）。
 * LLM 输出仍可能略有差异，可对比 {@link FlowGraphLogicHasher} 或收敛模型 temperature。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EtlFlowGraphMaterializer {

    private final EtlFlowPlannerAgent flowPlannerAgent;
    private final EtlPlanningContextBuilder planningContextBuilder;
    private final WarehouseBuildPlanService warehouseBuildPlanService;
    private final FlowService flowService;
    private final EtlFlowPlanningMessageService etlFlowPlanningMessageService;
    private final ObjectMapper objectMapper;
    private final EtlFlowGraphPostProcessor graphPostProcessor;

    public WarehouseBuildPlan resolvePlan(EtlFlowDraftSpec spec) {
        if (spec.getPlan() != null) {
            return spec.getPlan();
        }
        String msg = spec.getUserMessage() != null ? spec.getUserMessage().trim() : "";
        return warehouseBuildPlanService.planForQuestion(msg, spec.getRagSearchQuery());
    }

    public List<Long> effectiveDatasetIds(EtlFlowDraftSpec spec, WarehouseBuildPlan plan) {
        if (spec.getDatasetIds() != null && !spec.getDatasetIds().isEmpty()) {
            return spec.getDatasetIds();
        }
        if (plan != null && plan.getStartDatasetId() != null) {
            return List.of(plan.getStartDatasetId());
        }
        return List.of();
    }

    public EtlFlowPlannerAgent.PlannerResult planGraph(EtlFlowDraftSpec spec) {
        WarehouseBuildPlan plan = resolvePlan(spec);
        List<Long> datasetIds = effectiveDatasetIds(spec, plan);
        String trace = StringUtils.hasText(spec.getTraceId()) ? spec.getTraceId() : "etl-draft";
        String fp = EtlFlowDraftFingerprint.of(spec.toBuilder().plan(plan).build(), datasetIds);
        log.info("[{}] etl draft fingerprint={} datasets={}", trace, fp, datasetIds);
        var ctx = planningContextBuilder.build(spec.getUserMessage(), datasetIds.isEmpty() ? null : datasetIds, trace);
        boolean replace = Boolean.TRUE.equals(spec.getReplaceGraph());
        EtlFlowPlannerAgent.PlannerResult result = flowPlannerAgent.draftGraph(
                spec.getUserMessage(), plan, ctx,
                replace ? null : spec.getCurrentGraph(),
                spec.getFlowName(), trace, replace);
        graphPostProcessor.polish(result.graph());
        return result;
    }

    public EtlFlowPlannerAgent.PlannerResult planGraph(
            WarehouseBuildPlan plan,
            String userMessage,
            String flowName,
            List<Long> datasetIds,
            FlowSaveRequest currentGraph,
            String traceId) {
        return planGraph(EtlFlowDraftSpec.builder()
                .plan(plan)
                .userMessage(userMessage)
                .flowName(flowName)
                .datasetIds(datasetIds)
                .currentGraph(currentGraph)
                .traceId(traceId)
                .build());
    }

    public EtlFlow saveDraft(EtlFlowDraftSpec spec) {
        EtlFlowPlannerAgent.PlannerResult planned = planGraph(spec);
        FlowSaveRequest graph = planned.graph();
        WarehouseBuildPlan plan = resolvePlan(spec);
        applyInputDatasetRefs(graph, effectiveDatasetIds(spec, plan), plan);
        if (StringUtils.hasText(spec.getFlowName())) {
            graph.setName(spec.getFlowName());
        }
        if (StringUtils.hasText(spec.getSourceSessionKey())) {
            graph.setSourceSessionKey(spec.getSourceSessionKey());
        }
        if (spec.getFlowId() != null) {
            graph.setId(spec.getFlowId());
        }
        EtlNodeConfigNormalizer.applyDefaults(graph);
        EtlFlowNodeFieldSanitizer.normalizeGraph(graph);
        EtlFlow saved = flowService.saveFlow(graph);
        if (StringUtils.hasText(spec.getUserMessage())) {
            etlFlowPlanningMessageService.persist(saved.getId(), spec.getUserMessage());
        }
        return saved;
    }

    public EtlFlow saveWarehouseDraft(
            WarehouseBuildPlan plan,
            String userMessage,
            String flowName,
            String sourceSessionKey,
            Long flowId,
            Long startDatasetId) {
        List<Long> datasetIds = startDatasetId != null ? List.of(startDatasetId) : null;
        return saveDraft(EtlFlowDraftSpec.builder()
                .plan(plan)
                .userMessage(userMessage)
                .flowName(flowName)
                .sourceSessionKey(sourceSessionKey)
                .flowId(flowId)
                .datasetIds(datasetIds)
                .traceId("warehouse-materialize")
                .build());
    }

    public void applyInputDatasetRefs(FlowSaveRequest graph, List<Long> datasetIds, WarehouseBuildPlan plan) {
        if (graph.getNodes() == null) {
            return;
        }
        String refs;
        if (datasetIds != null && !datasetIds.isEmpty()) {
            refs = toRefsJson(datasetIds);
        } else if (plan != null && plan.getStartDatasetId() != null) {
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
}