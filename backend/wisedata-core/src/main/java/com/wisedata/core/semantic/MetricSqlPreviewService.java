package com.wisedata.core.semantic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.analytics.SemanticQueryCompiler;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.CompileOutcome;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.SemMetricMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MetricSqlPreviewService {

    private final SemMetricMapper metricMapper;
    private final SemanticQueryCompiler semanticQueryCompiler;

    public CompileOutcome preview(String metricCode, AnalyticsQuery override) {
        SemMetric metric = metricMapper.selectOne(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(SemMetric::getCode, metricCode)
                .eq(SemMetric::getStatus, SemanticStatus.PUBLISHED.name())
                .last("LIMIT 1"));
        if (metric == null) {
            throw new BizException("未找到已发布指标: " + metricCode);
        }
        AnalyticsQuery query = override != null ? override.copy() : new AnalyticsQuery();
        query.setMetricCode(metric.getCode());
        query.setMetricName(metric.getName());
        query.setMetricId(metric.getId());
        return semanticQueryCompiler.compile(query, true);
    }
}