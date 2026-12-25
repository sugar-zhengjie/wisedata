package com.wisedata.core.semantic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.MetricType;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.analytics.MandatoryFilterService;
import com.wisedata.core.analytics.RowPolicyService;
import com.wisedata.core.entity.BiMandatoryFilter;
import com.wisedata.core.entity.BiRowPolicy;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.core.analytics.AnalyticsSlotFiller;
import com.wisedata.core.entity.SemBinding;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.SemBindingMapper;
import com.wisedata.core.mapper.SemMetricMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class MetricCatalogService {

    private final SemMetricMapper metricMapper;
    private final SemBindingMapper bindingMapper;
    private final MandatoryFilterService mandatoryFilterService;
    private final RowPolicyService rowPolicyService;
    private final MetricSqlPreviewService sqlPreviewService;

    public Map<String, Object> detail(String code) {
        SemMetric metric = metricMapper.selectOne(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(SemMetric::getCode, code)
                .last("LIMIT 1"));
        if (metric == null) {
            throw new BizException("指标不存在");
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("metric", metric);
        map.put("metricType", MetricType.from(metric.getMetricType()).name());
        if (metric.getBaseMetricId() != null) {
            map.put("baseMetric", metricMapper.selectById(metric.getBaseMetricId()));
        }
        SemBinding binding = bindingMapper.selectOne(new LambdaQueryWrapper<SemBinding>()
                .eq(SemBinding::getLogicalType, "METRIC")
                .eq(SemBinding::getLogicalId, metric.getId())
                .last("LIMIT 1"));
        map.put("binding", binding);
        Long datasetId = binding != null ? binding.getDatasetId() : metric.getSourceDatasetId();
        if (datasetId != null) {
            List<BiMandatoryFilter> mandatory = mandatoryFilterService.list(datasetId);
            List<BiRowPolicy> policies = rowPolicyService.list(datasetId);
            map.put("mandatoryFilters", mandatory);
            map.put("rowPolicies", policies);
        }
        if ("PUBLISHED".equals(metric.getStatus())) {
            try {
                map.put("sqlPreview", sqlPreviewService.preview(code, null));
            } catch (RuntimeException ex) {
                map.put("sqlPreviewError", ex.getMessage());
            }
        }
        return map;
    }

    public List<AnalyticsSlotFiller.MetricHint> searchPublishedMetricHints(String question, int topK) {
        if (question == null || question.isBlank()) {
            return List.of();
        }
        String q = question.toLowerCase(Locale.ROOT);
        List<SemMetric> published = metricMapper.selectList(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(SemMetric::getStatus, SemanticStatus.PUBLISHED.name()));
        List<AnalyticsSlotFiller.MetricHint> hits = new ArrayList<>();
        for (SemMetric m : published) {
            if (m.getName() != null && q.contains(m.getName().toLowerCase(Locale.ROOT))) {
                hits.add(new AnalyticsSlotFiller.MetricHint(m.getId(), m.getCode(), m.getName()));
            } else if (m.getCode() != null && q.contains(m.getCode().toLowerCase(Locale.ROOT))) {
                hits.add(new AnalyticsSlotFiller.MetricHint(m.getId(), m.getCode(), m.getName()));
            }
            if (hits.size() >= topK) {
                break;
            }
        }
        return hits;
    }
}