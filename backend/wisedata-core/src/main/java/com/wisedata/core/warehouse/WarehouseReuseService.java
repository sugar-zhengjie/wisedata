package com.wisedata.core.warehouse;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.DatasetLayer;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.SemBinding;
import com.wisedata.core.entity.SemMetric;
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
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class WarehouseReuseService {

    private static final Set<String> REUSE_LAYERS = Set.of(
            DatasetLayer.DWS.name(), DatasetLayer.ADS.name(), DatasetLayer.DWD.name());

    private final DatasetService datasetService;
    private final SemanticService semanticService;
    private final SemBindingMapper semBindingMapper;
    private final HybridKnowledgeRetriever hybridKnowledgeRetriever;
    private final AskReadyProperties askReadyProperties;

    public WarehouseBuildPlan plan(String userMessage) {
        return plan(userMessage, null);
    }

    public WarehouseBuildPlan plan(String userMessage, String ragSearchQuery) {
        String q = userMessage != null ? userMessage.trim() : "";
        String ragQ = StringUtils.hasText(ragSearchQuery) ? ragSearchQuery.trim() : q;
        List<String> evidence = new ArrayList<>();
        if (!StringUtils.hasText(q)) {
            return WarehouseBuildPlan.builder()
                    .action("CLARIFY")
                    .needClarify(true)
                    .clarifyHint("请说明要分析的指标、时间范围与维度。")
                    .confidence(0)
                    .evidence(evidence)
                    .build();
        }
        var rag = hybridKnowledgeRetriever.retrieve(ragQ, null, null);
        for (var c : rag) {
            if (c.getSummary() != null) {
                evidence.add(c.getSummary());
            }
        }
        double ragBoost = Math.min(0.2, rag.size() * 0.03);
        boolean ragWeak = rag.isEmpty() && askReadyProperties.isRequireRagEvidenceForBuild();
        List<SemMetric> published = semanticService.listPublishedMetrics();
        SemMetric matched = published.stream()
                .filter(m -> q.contains(m.getName()) || q.toLowerCase(Locale.ROOT).contains(m.getCode().toLowerCase(Locale.ROOT)))
                .findFirst()
                .orElse(null);
        if (matched != null) {
            SemBinding binding = semBindingMapper.selectOne(new LambdaQueryWrapper<SemBinding>()
                    .eq(SemBinding::getLogicalType, "METRIC")
                    .eq(SemBinding::getLogicalId, matched.getId())
                    .eq(SemBinding::getStatus, SemanticStatus.PUBLISHED.name())
                    .last("LIMIT 1"));
            if (binding != null && binding.getDatasetId() != null) {
                DsDataset ds = datasetService.getById(binding.getDatasetId());
                if (REUSE_LAYERS.contains(ds.getLayer())) {
                    return WarehouseBuildPlan.builder()
                            .action("REUSE")
                            .startDatasetId(ds.getId())
                            .startLayer(ds.getLayer())
                            .skipLayers(List.of("ODS", "DWD"))
                            .confidence(0.86 + ragBoost)
                            .needClarify(false)
                            .evidence(List.of("metric:" + matched.getCode(), "dataset:" + ds.getId(), "layer:" + ds.getLayer()))
                            .build();
                }
            }
        }
        List<DsDataset> projectSets = datasetService.list();
        DsDataset dwd = projectSets.stream()
                .filter(d -> DatasetLayer.DWD.name().equalsIgnoreCase(d.getLayer()))
                .findFirst()
                .orElse(null);
        if (dwd != null) {
            evidence.add("dwd_candidate:" + dwd.getCode());
            double conf = 0.62 + ragBoost;
            boolean clarify = q.length() < 8 || conf < askReadyProperties.getMinConfidenceForExec() || ragWeak;
            return WarehouseBuildPlan.builder()
                    .action("PARTIAL")
                    .startDatasetId(dwd.getId())
                    .startLayer(DatasetLayer.DWD.name())
                    .skipLayers(List.of("ODS", "DWD"))
                    .missingLayers(List.of("DWS", "ADS"))
                    .confidence(conf)
                    .needClarify(clarify)
                    .clarifyHint(clarify ? (ragWeak ? "未检索到足够知识片段，请补充指标、时间范围与维度。" : "请补充时间粒度或维度以便汇总。") : null)
                    .evidence(evidence)
                    .build();
        }
        DsDataset ods = projectSets.stream()
                .filter(d -> DatasetLayer.ODS.name().equalsIgnoreCase(d.getLayer()))
                .findFirst()
                .orElse(null);
        if (ods != null) {
            evidence.add("ods:" + ods.getId());
        }
        double conf = 0.45 + ragBoost;
        boolean clarify = ragWeak || conf < askReadyProperties.getMinConfidenceForExec() || ods == null;
        return WarehouseBuildPlan.builder()
                .action("FULL")
                .startDatasetId(ods != null ? ods.getId() : null)
                .startLayer(DatasetLayer.ODS.name())
                .missingLayers(List.of("DWD", "DWS", "ADS"))
                .confidence(conf)
                .needClarify(clarify)
                .clarifyHint(clarify ? (ods == null ? "当前项目无 ODS 数据集，请先导入或注册 ODS。" : "将从 ODS 建仓；知识检索不足或置信度偏低，请确认业务口径与时间范围。") : null)
                .evidence(evidence)
                .build();
    }
}