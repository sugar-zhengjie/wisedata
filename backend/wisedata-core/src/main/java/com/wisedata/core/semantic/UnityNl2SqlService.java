package com.wisedata.core.semantic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.core.entity.SemBinding;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.SemBindingMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
@RequiredArgsConstructor
public class UnityNl2SqlService {

    private final SemanticService semanticService;
    private final SemBindingMapper bindingMapper;
    private final UnityOntologyService ontologyService;

    public Map<String, Object> translate(String naturalLanguage) {
        String q = naturalLanguage != null ? naturalLanguage.trim() : "";
        List<SemMetric> published = semanticService.listPublishedMetrics();
        Optional<SemMetric> match = published.stream()
                .filter(m -> q.contains(m.getName()) || q.contains(m.getCode()))
                .findFirst();
        if (match.isEmpty() && !q.isBlank()) {
            String lower = q.toLowerCase(Locale.ROOT);
            match = published.stream()
                    .filter(m -> lower.contains(m.getCode().toLowerCase(Locale.ROOT)))
                    .findFirst();
        }
        if (match.isEmpty()) {
            return Map.of(
                    "success", false,
                    "usedSemanticLayer", false,
                    "estimatedAccuracy", ontologyService.estimateNl2SqlAccuracy(false),
                    "message", "未匹配已发布指标，请补充 Unity 语义绑定以降低 SQL 幻觉");
        }
        SemMetric metric = match.get();
        SemBinding binding = bindingMapper.selectOne(new LambdaQueryWrapper<SemBinding>()
                .eq(SemBinding::getLogicalType, "METRIC")
                .eq(SemBinding::getLogicalId, metric.getId())
                .eq(SemBinding::getStatus, "PUBLISHED")
                .last("LIMIT 1"));
        if (binding == null) {
            binding = bindingMapper.selectOne(new LambdaQueryWrapper<SemBinding>()
                    .eq(SemBinding::getLogicalType, "METRIC")
                    .eq(SemBinding::getLogicalId, metric.getId())
                    .last("LIMIT 1"));
        }
        String tableRef = binding != null && binding.getDatasetId() != null
                ? "ds_dataset_" + binding.getDatasetId()
                : "semantic_virtual";
        String column = binding != null && binding.getColumnName() != null
                ? binding.getColumnName()
                : metric.getCode();
        String formula = metric.getFormula() != null && !metric.getFormula().isBlank()
                ? metric.getFormula()
                : "SUM(" + column + ")";
        String sql = "SELECT " + formula + " AS " + metric.getCode()
                + " FROM " + tableRef
                + " /* Unity Semantics: " + metric.getName() + " */";
        return Map.of(
                "success", true,
                "usedSemanticLayer", true,
                "estimatedAccuracy", ontologyService.estimateNl2SqlAccuracy(true),
                "metricCode", metric.getCode(),
                "metricName", metric.getName(),
                "sql", sql);
    }
}