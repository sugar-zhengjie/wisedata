package com.wisedata.core.semantic.osi;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.core.entity.SemDerivedDataset;
import com.wisedata.core.entity.SemDimension;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.SemDerivedDatasetMapper;
import com.wisedata.core.mapper.SemDimensionMapper;
import com.wisedata.core.mapper.SemMetricMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SemanticModelAssembler {

    private final SemDerivedDatasetMapper derivedDatasetMapper;
    private final SemMetricMapper metricMapper;
    private final SemDimensionMapper dimensionMapper;
    private final MetricDependencyService metricDependencyService;

    public Map<String, Object> loadProjectSnapshot() {
        long projectId = ProjectContextHolder.requireProjectId();
        List<SemDerivedDataset> derived = derivedDatasetMapper.selectList(
                new LambdaQueryWrapper<SemDerivedDataset>().eq(SemDerivedDataset::getProjectId, projectId));
        List<SemMetric> metrics = metricMapper.selectList(
                new LambdaQueryWrapper<SemMetric>().eq(SemMetric::getProjectId, projectId));
        List<SemDimension> dimensions = dimensionMapper.selectList(
                new LambdaQueryWrapper<SemDimension>().eq(SemDimension::getProjectId, projectId));
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("derivedDatasets", derived);
        map.put("metrics", metrics);
        map.put("dimensions", dimensions);
        return map;
    }

    public List<SemMetric> metricsOnDerivedDataset(Long derivedDatasetId) {
        return metricMapper.selectList(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(SemMetric::getDerivedDatasetId, derivedDatasetId));
    }

    public List<SemMetric> publishedMetrics() {
        return metricMapper.selectList(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(SemMetric::getStatus, SemanticStatus.PUBLISHED.name()));
    }

    public Map<String, Object> metricLogicBundle(String code) {
        SemMetric metric = metricMapper.selectOne(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(SemMetric::getCode, code)
                .last("LIMIT 1"));
        if (metric == null) {
            return Map.of();
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("metric", metric);
        map.put("dependencies", metricDependencyService.listForMetric(metric.getId()));
        if (metric.getDerivedDatasetId() != null) {
            map.put("derivedDataset", derivedDatasetMapper.selectById(metric.getDerivedDatasetId()));
        }
        List<Map<String, Object>> depMetrics = new ArrayList<>();
        for (var dep : metricDependencyService.listForMetric(metric.getId())) {
            if (dep.getDependsOnMetricId() != null) {
                SemMetric ref = metricMapper.selectById(dep.getDependsOnMetricId());
                if (ref != null) {
                    depMetrics.add(Map.of("code", ref.getCode(), "metric", ref));
                }
            } else if (dep.getDependsOnMetricCode() != null) {
                depMetrics.add(Map.of("code", dep.getDependsOnMetricCode()));
            }
        }
        map.put("dependencyMetrics", depMetrics);
        return map;
    }
}