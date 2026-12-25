package com.wisedata.core.semantic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.entity.SemDimension;
import com.wisedata.core.entity.SemEntity;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.SemDimensionMapper;
import com.wisedata.core.mapper.SemEntityMapper;
import com.wisedata.core.mapper.SemMetricMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class UnityOntologyService {

    private final SemEntityMapper entityMapper;
    private final SemMetricMapper metricMapper;
    private final SemDimensionMapper dimensionMapper;

    public Map<String, Object> exportOntology() {
        long projectId = ProjectContextHolder.requireProjectId();
        List<SemEntity> entities = entityMapper.selectList(new LambdaQueryWrapper<SemEntity>()
                .eq(SemEntity::getProjectId, projectId)
                .orderByDesc(SemEntity::getId));
        List<SemMetric> metrics = metricMapper.selectList(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, projectId)
                .orderByDesc(SemMetric::getId));
        List<SemDimension> dimensions = dimensionMapper.selectList(new LambdaQueryWrapper<SemDimension>()
                .eq(SemDimension::getProjectId, projectId)
                .orderByDesc(SemDimension::getId));
        Map<String, Object> m = new HashMap<>();
        m.put("entities", entities);
        m.put("metrics", metrics);
        m.put("dimensions", dimensions);
        m.put("summary", Map.of(
                "entityCount", entities.size(),
                "metricCount", metrics.size(),
                "publishedMetrics", metrics.stream().filter(x -> "PUBLISHED".equals(x.getStatus())).count()));
        return m;
    }

    public double estimateNl2SqlAccuracy(boolean usePublishedSemantics) {
        return usePublishedSemantics ? 0.92 : 0.67;
    }
}