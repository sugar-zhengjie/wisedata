package com.wisedata.core.semantic.osi;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.MetricExpressionKind;
import com.wisedata.common.enums.MetricType;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.core.config.SemanticProperties;
import com.wisedata.core.entity.EtlFlowNode;
import com.wisedata.core.entity.SemDerivedDataset;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.EtlFlowNodeMapper;
import com.wisedata.core.mapper.SemDerivedDatasetMapper;
import com.wisedata.core.semantic.SemanticService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class EtlSemanticExtractor {

    public static final String ORIGIN_ETL = "ETL_AUTO";

    private final SemanticProperties semanticProperties;
    private final EtlFlowNodeMapper nodeMapper;
    private final DerivedDatasetService derivedDatasetService;
    private final SemDerivedDatasetMapper derivedDatasetMapper;
    private final SemanticService semanticService;
    private final MetricDependencyService metricDependencyService;
    private final ObjectMapper objectMapper;

    @Transactional
    public List<String> extractAfterDatasetRegister(Long flowId, String nodeKey, Long outputDatasetId) {
        if (!semanticProperties.isEtlAutoExtract() || flowId == null || outputDatasetId == null) {
            return List.of();
        }
        EtlFlowNode node = nodeMapper.selectOne(new LambdaQueryWrapper<EtlFlowNode>()
                .eq(EtlFlowNode::getFlowId, flowId)
                .eq(EtlFlowNode::getNodeKey, nodeKey)
                .last("LIMIT 1"));
        if (node == null || !StringUtils.hasText(node.getNodeConfigJson())) {
            return List.of();
        }
        String nodeType = node.getNodeType() == null ? "" : node.getNodeType().toUpperCase(Locale.ROOT);
        if (!"GROUP_AGGREGATE".equals(nodeType) && !"OUTPUT".equals(nodeType)) {
            return List.of();
        }
        if ("OUTPUT".equals(nodeType)) {
            return extractFromUpstreamAgg(flowId, outputDatasetId);
        }
        return extractFromGroupAggregateNode(node, outputDatasetId);
    }

    private List<String> extractFromUpstreamAgg(Long flowId, Long outputDatasetId) {
        List<EtlFlowNode> nodes = nodeMapper.selectList(new LambdaQueryWrapper<EtlFlowNode>()
                .eq(EtlFlowNode::getFlowId, flowId));
        for (EtlFlowNode n : nodes) {
            if ("GROUP_AGGREGATE".equalsIgnoreCase(n.getNodeType())) {
                return extractFromGroupAggregateNode(n, outputDatasetId);
            }
        }
        return List.of();
    }

    private List<String> extractFromGroupAggregateNode(EtlFlowNode node, Long outputDatasetId) {
        List<String> created = new ArrayList<>();
        try {
            JsonNode root = objectMapper.readTree(node.getNodeConfigJson());
            ObjectNode definition = objectMapper.createObjectNode();
            definition.set("groupBy", root.path("groupBy"));
            definition.set("aggregates", root.path("aggregates"));
            definition.put("nodeType", node.getNodeType());
            definition.put("nodeKey", node.getNodeKey());

            String code = "etl_" + node.getFlowId() + "_" + node.getNodeKey();
            SemDerivedDataset existing = derivedDatasetMapper.selectOne(new LambdaQueryWrapper<SemDerivedDataset>()
                    .eq(SemDerivedDataset::getProjectId, ProjectContextHolder.requireProjectId())
                    .eq(SemDerivedDataset::getCode, code)
                    .last("LIMIT 1"));
            SemDerivedDataset derived = existing != null ? existing : new SemDerivedDataset();
            derived.setCode(code);
            derived.setName(node.getNodeName() != null ? node.getNodeName() : code);
            derived.setDefinitionKind("STRUCTURED_ETL");
            derived.setDefinitionJson(definition.toString());
            derived.setMaterializedDatasetId(outputDatasetId);
            derived.setOrigin(ORIGIN_ETL);
            ObjectNode refs = objectMapper.createObjectNode();
            refs.put("flowId", node.getFlowId());
            refs.put("nodeKey", node.getNodeKey());
            derived.setSourceRefsJson(refs.toString());
            derived = derivedDatasetService.saveDraft(derived);
            created.add("derived:" + derived.getCode());

            JsonNode aggregates = root.path("aggregates");
            if (aggregates.isArray()) {
                for (JsonNode agg : aggregates) {
                    String alias = agg.path("alias").asText("");
                    if (!StringUtils.hasText(alias)) {
                        continue;
                    }
                    String fn = agg.path("fn").asText("sum").toUpperCase(Locale.ROOT);
                    String column = agg.path("column").asText("*");
                    String formula = buildFormula(fn, column);
                    SemMetric m = new SemMetric();
                    m.setCode(code + "__" + alias);
                    m.setName(alias);
                    m.setFormula(formula);
                    m.setAggFn(fn);
                    m.setMetricType(MetricType.ATOMIC.name());
                    m.setExpressionKind(MetricExpressionKind.SQL_AGG.name());
                    m.setOrigin(ORIGIN_ETL);
                    m.setSourceDatasetId(outputDatasetId);
                    m.setDerivedDatasetId(derived.getId());
                    m.setConfidence(0.85);
                    m = semanticService.saveMetricDraft(m);
                    metricDependencyService.syncFromMetric(m);
                    created.add("metric:" + m.getCode());
                }
            }
        } catch (Exception ex) {
            log.warn("etl semantic extract skipped flow={} node={}: {}", node.getFlowId(), node.getNodeKey(), ex.getMessage());
        }
        return created;
    }

    private static String buildFormula(String fn, String column) {
        if ("*".equals(column)) {
            return fn + "(*)";
        }
        return fn + "(" + column + ")";
    }

    public Map<String, Object> proposeFromFlow(Long flowId) {
        List<EtlFlowNode> nodes = nodeMapper.selectList(new LambdaQueryWrapper<EtlFlowNode>()
                .eq(EtlFlowNode::getFlowId, flowId)
                .orderByAsc(EtlFlowNode::getId));
        List<Map<String, Object>> proposals = new ArrayList<>();
        for (EtlFlowNode node : nodes) {
            if (!"GROUP_AGGREGATE".equalsIgnoreCase(node.getNodeType())) {
                continue;
            }
            proposals.add(Map.of(
                    "nodeKey", node.getNodeKey(),
                    "nodeName", node.getNodeName() != null ? node.getNodeName() : node.getNodeKey(),
                    "draftCode", "etl_" + flowId + "_" + node.getNodeKey()));
        }
        return Map.of("flowId", flowId, "proposals", proposals, "applyHint", "发布 Flow 并运行 OUTPUT 后自动提取，或手动创建派生数据集");
    }
}