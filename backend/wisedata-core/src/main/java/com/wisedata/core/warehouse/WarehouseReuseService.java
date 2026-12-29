package com.wisedata.core.warehouse;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.DatasetLayer;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.core.analytics.BiReportIntent;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.SemBinding;
import com.wisedata.core.entity.SemDimension;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.common.workflow.WorkflowTraceContext;
import com.wisedata.core.config.AskReadyProperties;
import com.wisedata.core.knowledge.HybridKnowledgeRetriever;
import com.wisedata.core.mapper.SemBindingMapper;
import com.wisedata.core.semantic.SemanticService;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class WarehouseReuseService {

    private static final Set<String> REUSE_LAYERS = Set.of(
            DatasetLayer.DWS.name(), DatasetLayer.ADS.name(), DatasetLayer.DWD.name(),
            DatasetLayer.DIM.name(), DatasetLayer.ODS.name());

    private final DatasetService datasetService;
    private final SemanticService semanticService;
    private final SemBindingMapper semBindingMapper;
    private final HybridKnowledgeRetriever hybridKnowledgeRetriever;
    private final AskReadyProperties askReadyProperties;

    public WarehouseBuildPlan plan(String userMessage) {
        return plan(userMessage, null, false);
    }

    public WarehouseBuildPlan plan(String userMessage, String ragSearchQuery) {
        return plan(userMessage, ragSearchQuery, false);
    }

    /**
     * @deprecated 与 {@link #plan(String)} / {@link WarehouseBuildPlanService} 对齐，避免 ETL 与问数规划分歧。
     */
    @Deprecated
    public WarehouseBuildPlan planForEtlDraft(String userMessage) {
        return plan(userMessage, null, false);
    }

    public WarehouseBuildPlan plan(String userMessage, String ragSearchQuery, boolean skipHybridRag) {
        String q = userMessage != null ? userMessage.trim() : "";
        String ragQ = StringUtils.hasText(ragSearchQuery) ? ragSearchQuery.trim() : q;
        WarehouseAskIntent intent = WarehouseLayerIntentHelper.classifyIntent(q);
        List<String> evidence = new ArrayList<>();
        if (!StringUtils.hasText(q)) {
            return annotate(WarehouseBuildPlan.builder()
                    .action("CLARIFY")
                    .needClarify(true)
                    .clarifyHint(clarifyHintForIntent(intent))
                    .warehouseIntent(intent.name())
                    .confidence(0)
                    .evidence(evidence)
                    .build(), q);
        }
        WorkflowTraceContext.setAttribute("traceSource", skipHybridRag ? "etl_draft" : "warehouse_plan");
        var rag = skipHybridRag ? List.<com.wisedata.core.knowledge.HybridKnowledgeRetriever.RankedChunk>of()
                : hybridKnowledgeRetriever.retrieve(ragQ, null, null);
        for (var c : rag) {
            if (c.getSummary() != null) {
                evidence.add(c.getSummary());
            }
        }
        double ragBoost = Math.min(0.2, rag.size() * 0.03);
        boolean ragWeak = rag.isEmpty() && askReadyProperties.isRequireRagEvidenceForBuild();

        List<String> targetLayers = WarehouseLayerIntentHelper.resolveTargetLayers(q);
        evidence.add("warehouse_intent:" + intent.name());
        List<DsDataset> projectSets = datasetService.listWarehouseSemantic();
        Map<String, Long> reuseByLayer = resolveReuseByLayer(q, targetLayers, projectSets, evidence);

        String highestTarget = targetLayers.get(targetLayers.size() - 1);
        boolean highestSatisfied = reuseByLayer.containsKey(highestTarget);

        List<String> buildLayers = new ArrayList<>();
        for (String layer : targetLayers) {
            if (!reuseByLayer.containsKey(layer)) {
                buildLayers.add(layer);
            }
        }

        Long startDatasetId = null;
        String startLayer = null;
        for (int i = targetLayers.size() - 1; i >= 0; i--) {
            String layer = targetLayers.get(i);
            if (reuseByLayer.containsKey(layer)) {
                startDatasetId = reuseByLayer.get(layer);
                startLayer = layer;
                break;
            }
        }
        if (startDatasetId == null) {
            DsDataset ods = firstAtLayer(projectSets, DatasetLayer.ODS.name());
            if (ods != null) {
                startDatasetId = ods.getId();
                startLayer = DatasetLayer.ODS.name();
            }
        }

        List<String> skipLayers = new ArrayList<>();
        for (String layer : targetLayers) {
            if (reuseByLayer.containsKey(layer) && !buildLayers.contains(layer)) {
                skipLayers.add(layer);
            }
        }

        if (buildLayers.isEmpty() && highestSatisfied && startDatasetId != null) {
            evidence.add("reuse_layers:" + reuseByLayer.keySet());
            return annotate(WarehouseBuildPlan.builder()
                    .action("REUSE")
                    .startDatasetId(startDatasetId)
                    .startLayer(startLayer)
                    .targetLayers(targetLayers)
                    .buildLayers(List.of())
                    .reuseDatasetByLayer(reuseByLayer)
                    .skipLayers(skipLayers)
                    .missingLayers(List.of())
                    .warehouseIntent(intent.name())
                    .confidence(0.84 + ragBoost)
                    .needClarify(false)
                    .evidence(evidence)
                    .build(), q);
        }

        if (buildLayers.isEmpty() && startDatasetId == null) {
            double conf = 0.45 + ragBoost;
            boolean clarify = ragWeak || conf < askReadyProperties.getMinConfidenceForExec();
            if (projectSets.isEmpty()) {
                clarify = true;
            }
            return annotate(WarehouseBuildPlan.builder()
                    .action("FULL")
                    .startDatasetId(null)
                    .startLayer(DatasetLayer.ODS.name())
                    .targetLayers(targetLayers)
                    .buildLayers(new ArrayList<>(targetLayers))
                    .reuseDatasetByLayer(reuseByLayer)
                    .skipLayers(skipLayers)
                    .missingLayers(new ArrayList<>(targetLayers))
                    .warehouseIntent(intent.name())
                    .confidence(conf)
                    .needClarify(clarify)
                    .clarifyHint(clarify ? fullBuildClarify(intent) : null)
                    .evidence(evidence)
                    .build(), q);
        }

        double conf = 0.58 + ragBoost + Math.min(0.15, reuseByLayer.size() * 0.05);
        boolean clarify = q.length() < 8 || conf < askReadyProperties.getMinConfidenceForExec() || ragWeak;
        String action = reuseByLayer.isEmpty() && DatasetLayer.ODS.name().equalsIgnoreCase(startLayer)
                ? "FULL" : "PARTIAL";
        evidence.add("target_layers:" + targetLayers);
        evidence.add("build_layers:" + buildLayers);
        evidence.add("reuse:" + reuseByLayer);
        return annotate(WarehouseBuildPlan.builder()
                .action(action)
                .startDatasetId(startDatasetId)
                .startLayer(startLayer)
                .targetLayers(targetLayers)
                .buildLayers(buildLayers)
                .reuseDatasetByLayer(reuseByLayer)
                .skipLayers(skipLayers)
                .missingLayers(buildLayers)
                .warehouseIntent(intent.name())
                .confidence(conf)
                .needClarify(clarify)
                .clarifyHint(clarify ? partialBuildClarify(intent, ragWeak, reuseByLayer, buildLayers) : null)
                .evidence(evidence)
                .build(), q);
    }

    private static String clarifyHintForIntent(WarehouseAskIntent intent) {
        return switch (intent) {
            case CLEANING_TO_DWD -> "请说明要清洗的 ODS 表、过滤规则或目标 DWD 表名。";
            case ANALYTICS_AGGREGATE -> "请说明要汇总/统计的指标、时间范围与维度（将优先使用 DWS/ADS）。";
            case ANALYTICS_DETAIL -> "请说明要分析的指标、时间范围与维度（默认收敛到 DWS 汇总层）。";
        };
    }

    private static String fullBuildClarify(WarehouseAskIntent intent) {
        if (intent == WarehouseAskIntent.CLEANING_TO_DWD) {
            return "当前缺少 ODS 或 DWD；请先注册 ODS，再通过 ETL/AI 清洗生成 DWD（指标与维度将在 DWD 入仓后自动发现）。";
        }
        if (intent == WarehouseAskIntent.ANALYTICS_AGGREGATE) {
            return "当前项目缺少汇总层（DWS/ADS）可复用表；请先自 ODS 建 DWD，再收敛到 DWS 或说明从哪一层接入。";
        }
        return "当前项目缺少可复用的分层表，且无 ODS 入口；请先注册 ODS 或说明从哪一层接入。";
    }

    private static String partialBuildClarify(WarehouseAskIntent intent, boolean ragWeak,
                                             Map<String, Long> reuseByLayer, List<String> buildLayers) {
        if (ragWeak) {
            return "未检索到足够知识片段，请补充指标、时间范围与维度。";
        }
        if (intent == WarehouseAskIntent.CLEANING_TO_DWD) {
            return "将复用 " + reuseByLayer.keySet() + "，并为 " + buildLayers + " 生成 ODS→DWD 清洗 ETL；完成后自动语义发现。";
        }
        if (intent == WarehouseAskIntent.ANALYTICS_AGGREGATE) {
            return "将复用 " + reuseByLayer.keySet() + "，并为 " + buildLayers + " 生成汇总层 ETL；问数将使用 DWS/ADS 已发布指标。";
        }
        return "将复用 " + reuseByLayer.keySet() + "，并为 " + buildLayers + " 生成 ETL（问数结果默认登记在 DWS）；请确认口径与时间范围。";
    }

    private static WarehouseBuildPlan annotate(WarehouseBuildPlan plan, String question) {
        BiReportIntent intent = BiReportIntent.parse(question);
        plan.setBiChartType(intent.chartType());
        plan.setBiChartDimension(intent.dimension());
        plan.setBiChartMeasure(intent.measure());
        plan.setBiChartSpecified(intent.specified());
        WarehouseBuildPlanMaps.normalizeDatasetIds(plan);
        return plan;
    }

    /**
     * 按目标分层扫描：语义指标/维度绑定 + 项目内同层数据集（名称/code 与问句相关）可复用则不入仓。
     */
    private Map<String, Long> resolveReuseByLayer(String q, List<String> targetLayers,
                                                    List<DsDataset> projectSets, List<String> evidence) {
        Map<String, Long> reuse = new LinkedHashMap<>();
        String lower = q.toLowerCase(Locale.ROOT);

        for (SemMetric m : semanticService.listPublishedMetrics()) {
            if (!mentionsSemantic(q, lower, m.getName(), m.getCode())) {
                continue;
            }
            bindDatasetAtLayer(m.getId(), "METRIC", m.getCode(), targetLayers, reuse, evidence);
        }
        for (SemDimension d : semanticService.listDimensions(SemanticStatus.PUBLISHED.name())) {
            if (!mentionsSemantic(q, lower, d.getName(), d.getCode())) {
                continue;
            }
            bindDatasetAtLayer(d.getId(), "DIMENSION", d.getCode(), targetLayers, reuse, evidence);
        }

        for (String layer : targetLayers) {
            if (reuse.containsKey(layer)) {
                continue;
            }
            pickDatasetForLayer(layer, projectSets, q, lower).ifPresent(ds -> {
                reuse.put(layer, ds.getId());
                evidence.add("dataset_reuse:" + layer + ":" + ds.getCode());
            });
        }
        return reuse;
    }

    private void bindDatasetAtLayer(Long logicalId, String logicalType, String code,
                                    List<String> targetLayers, Map<String, Long> reuse, List<String> evidence) {
        List<SemBinding> bindings = semBindingMapper.selectList(new LambdaQueryWrapper<SemBinding>()
                .eq(SemBinding::getLogicalType, logicalType)
                .eq(SemBinding::getLogicalId, logicalId)
                .eq(SemBinding::getStatus, SemanticStatus.PUBLISHED.name()));
        for (SemBinding binding : bindings) {
            if (binding.getDatasetId() == null) {
                continue;
            }
            DsDataset ds = datasetService.getById(binding.getDatasetId());
            if (ds == null || ds.getLayer() == null) {
                continue;
            }
            String layer = ds.getLayer().toUpperCase(Locale.ROOT);
            if (!REUSE_LAYERS.contains(layer) || !layerInTargets(targetLayers, layer)) {
                continue;
            }
            reuse.putIfAbsent(layer, ds.getId());
            evidence.add("semantic_" + logicalType.toLowerCase(Locale.ROOT) + ":" + code + "@" + layer);
        }
    }

    private static Optional<DsDataset> pickDatasetForLayer(String layer, List<DsDataset> projectSets,
                                                           String q, String lower) {
        List<DsDataset> atLayer = projectSets.stream()
                .filter(d -> layer.equalsIgnoreCase(d.getLayer()))
                .toList();
        if (atLayer.isEmpty()) {
            return Optional.empty();
        }
        for (DsDataset d : atLayer) {
            if (d.getCode() != null && lower.contains(d.getCode().toLowerCase(Locale.ROOT))) {
                return Optional.of(d);
            }
            if (d.getName() != null && q.contains(d.getName())) {
                return Optional.of(d);
            }
        }
        if (atLayer.size() == 1) {
            return Optional.of(atLayer.getFirst());
        }
        return Optional.empty();
    }

    private static DsDataset firstAtLayer(List<DsDataset> sets, String layer) {
        return sets.stream()
                .filter(d -> layer.equalsIgnoreCase(d.getLayer()))
                .findFirst()
                .orElse(null);
    }

    private static boolean layerInTargets(List<String> targetLayers, String layer) {
        return targetLayers.stream().anyMatch(t -> t.equalsIgnoreCase(layer));
    }

    private static boolean mentionsSemantic(String q, String lower, String name, String code) {
        if (StringUtils.hasText(name) && q.contains(name)) {
            return true;
        }
        return StringUtils.hasText(code) && lower.contains(code.toLowerCase(Locale.ROOT));
    }
}