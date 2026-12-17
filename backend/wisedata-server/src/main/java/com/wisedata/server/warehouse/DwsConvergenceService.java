package com.wisedata.server.warehouse;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.DatasetLayer;
import com.wisedata.common.enums.EtlNodeType;
import com.wisedata.common.enums.MetricType;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.entity.SemBinding;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.SemBindingMapper;
import com.wisedata.core.mapper.SemMetricMapper;
import com.wisedata.core.semantic.MetricMaterializePlanner;
import com.wisedata.etl.flow.FlowService;
import com.wisedata.etl.flow.dto.FlowEdgeRequest;
import com.wisedata.etl.flow.dto.FlowNodeRequest;
import com.wisedata.etl.flow.dto.FlowSaveRequest;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class DwsConvergenceService {

    private final SemMetricMapper metricMapper;
    private final SemBindingMapper bindingMapper;
    private final MetricMaterializePlanner materializePlanner;
    private final FlowService flowService;

    public Map<String, Object> plan(ConvergenceRequest request) {
        if (request.getMetricCodes() == null || request.getMetricCodes().isEmpty()) {
            throw new BizException("metricCodes required");
        }
        List<String> metricCols = new ArrayList<>();
        Long sourceDatasetId = null;
        for (String code : request.getMetricCodes()) {
            SemMetric metric = metricMapper.selectOne(new LambdaQueryWrapper<SemMetric>()
                    .eq(SemMetric::getProjectId, ProjectContextHolder.requireProjectId())
                    .eq(SemMetric::getCode, code)
                    .eq(SemMetric::getStatus, SemanticStatus.PUBLISHED.name())
                    .last("LIMIT 1"));
            if (metric == null) {
                throw new BizException("未发布指标: " + code);
            }
            if (MetricType.from(metric.getMetricType()) != MetricType.DERIVED
                    && MetricType.from(metric.getMetricType()) != MetricType.ATOMIC) {
                throw new BizException("指标类型不支持汇总: " + code);
            }
            metricCols.add(code);
            Long ds = resolveDatasetId(metric);
            if (sourceDatasetId == null) {
                sourceDatasetId = ds;
            }
        }
        String tableCode = request.getTableCode() != null ? request.getTableCode() : "metrics_" + System.currentTimeMillis();
        Map<String, Object> materialize = materializePlanner.plan(tableCode,
                request.getDimensionColumns(), metricCols);
        materialize.put("sourceDatasetId", sourceDatasetId);
        return materialize;
    }

    public Map<String, Object> apply(ConvergenceRequest request) {
        Map<String, Object> plan = plan(request);
        Long sourceId = plan.get("sourceDatasetId") instanceof Number n ? n.longValue() : null;
        String code = String.valueOf(plan.get("datasetCode"));
        FlowSaveRequest flow = buildFlow(sourceId, code, request.getDimensionColumns(), request.getMetricCodes());
        var saved = flowService.saveFlow(flow);
        Map<String, Object> result = new LinkedHashMap<>(plan);
        result.put("flowId", saved.getId());
        if (Boolean.TRUE.equals(request.getSwitchReadPath()) && request.getMetricCodes() != null) {
            for (String metricCode : request.getMetricCodes()) {
                SemMetric metric = metricMapper.selectOne(new LambdaQueryWrapper<SemMetric>()
                        .eq(SemMetric::getProjectId, ProjectContextHolder.requireProjectId())
                        .eq(SemMetric::getCode, metricCode)
                        .last("LIMIT 1"));
                if (metric != null) {
                    metric.setSourceDatasetId(null);
                    metricMapper.updateById(metric);
                }
            }
        }
        return result;
    }

    private FlowSaveRequest buildFlow(Long sourceDatasetId, String outCode, List<String> dims, List<String> metrics) {
        FlowSaveRequest req = new FlowSaveRequest();
        req.setName("dws_conv_" + outCode);
        req.setDescription("指标汇总收敛自动生成");
        String inputRefs = sourceDatasetId != null ? "[" + sourceDatasetId + "]" : "[]";
        String groupPrompt = "GROUP BY " + (dims == null || dims.isEmpty() ? "1" : String.join(", ", dims))
                + " 聚合 " + String.join(", ", metrics);
        List<FlowNodeRequest> nodes = List.of(
                node("input", "源表", EtlNodeType.INPUT.name(), inputRefs, null, null, null, 0),
                node("agg", "DWS 聚合", EtlNodeType.GROUP_AGGREGATE.name(), "[]", groupPrompt, null, null, 200),
                node("output", "输出", EtlNodeType.OUTPUT.name(), "[]", null, DatasetLayer.DWS.name(), outCode, 400)
        );
        List<FlowEdgeRequest> edges = List.of(edge("input", "agg"), edge("agg", "output"));
        req.setNodes(nodes);
        req.setEdges(edges);
        return req;
    }

    private static FlowNodeRequest node(String key, String name, String type, String inputRefs, String prompt,
                                        String layer, String outCode, int x) {
        FlowNodeRequest n = new FlowNodeRequest();
        n.setNodeKey(key);
        n.setNodeName(name);
        n.setNodeType(type);
        n.setInputDatasetRefs(inputRefs);
        n.setPrompt(prompt);
        n.setTargetLayer(layer);
        n.setOutputDatasetCode(outCode);
        n.setPositionX(x);
        n.setPositionY(0);
        return n;
    }

    private static FlowEdgeRequest edge(String from, String to) {
        FlowEdgeRequest e = new FlowEdgeRequest();
        e.setFromNodeKey(from);
        e.setToNodeKey(to);
        return e;
    }

    private Long resolveDatasetId(SemMetric metric) {
        SemBinding binding = bindingMapper.selectOne(new LambdaQueryWrapper<SemBinding>()
                .eq(SemBinding::getLogicalType, "METRIC")
                .eq(SemBinding::getLogicalId, metric.getId())
                .last("LIMIT 1"));
        if (binding != null && binding.getDatasetId() != null) {
            return binding.getDatasetId();
        }
        return metric.getSourceDatasetId();
    }

    @Data
    public static class ConvergenceRequest {
        private List<String> metricCodes;
        private List<String> dimensionColumns;
        private String tableCode;
        private Boolean switchReadPath;
    }
}