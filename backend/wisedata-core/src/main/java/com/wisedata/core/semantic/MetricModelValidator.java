package com.wisedata.core.semantic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.enums.MetricExpressionKind;
import com.wisedata.common.enums.MetricType;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.entity.SemBinding;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.SemBindingMapper;
import com.wisedata.core.mapper.SemMetricMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class MetricModelValidator {

    private final SemMetricMapper metricMapper;
    private final SemBindingMapper bindingMapper;
    private final MetricSourceEligibilityService sourceEligibilityService;

    public void normalizeDraft(SemMetric metric) {
        MetricType type = MetricType.from(metric.getMetricType());
        metric.setMetricType(type.name());
        if (metric.getExpressionKind() == null || metric.getExpressionKind().isBlank()) {
            metric.setExpressionKind(MetricExpressionKind.SQL_AGG.name());
        }
        if (type == MetricType.ATOMIC) {
            if (metric.getAggFn() == null || metric.getAggFn().isBlank()) {
                metric.setAggFn("SUM");
            }
            metric.setBaseMetricId(null);
        }
        if (type == MetricType.COMPOSITE && MetricExpressionKind.from(metric.getExpressionKind()) == MetricExpressionKind.SQL_AGG) {
            metric.setExpressionKind(MetricExpressionKind.COMPOSE.name());
        }
        if (type == MetricType.DERIVED && metric.getBaseMetricId() == null) {
            throw new BizException("派生指标必须选择原子/基础指标");
        }
    }

    public void validateForPublish(SemMetric metric) {
        MetricType type = MetricType.from(metric.getMetricType());
        if (type == MetricType.DERIVED) {
            if (metric.getBaseMetricId() == null) {
                throw new BizException("派生指标缺少 baseMetricId");
            }
            SemMetric base = metricMapper.selectById(metric.getBaseMetricId());
            if (base == null || !SemanticStatus.PUBLISHED.name().equals(base.getStatus())) {
                throw new BizException("派生指标依赖的基础指标尚未发布");
            }
            if (hasCycle(metric.getId(), metric.getBaseMetricId())) {
                throw new BizException("指标依赖存在循环");
            }
            return;
        }
        if (type == MetricType.COMPOSITE) {
            MetricExpressionKind ek = MetricExpressionKind.from(metric.getExpressionKind());
            if (ek != MetricExpressionKind.COMPOSE && ek != MetricExpressionKind.WINDOW) {
                throw new BizException("复合指标须设置 expression_kind 为 COMPOSE 或 WINDOW");
            }
            if (metric.getExpressionJson() == null || metric.getExpressionJson().isBlank()) {
                throw new BizException("复合指标缺少 expression_json");
            }
            return;
        }
        boolean hasFormula = metric.getFormula() != null && !metric.getFormula().isBlank();
        if (!hasFormula) {
            throw new BizException("原子指标需要填写公式或完成物理绑定");
        }
        Long datasetId = metric.getSourceDatasetId();
        if (datasetId == null) {
            SemBinding binding = bindingMapper.selectOne(new LambdaQueryWrapper<SemBinding>()
                    .eq(SemBinding::getLogicalType, "METRIC")
                    .eq(SemBinding::getLogicalId, metric.getId())
                    .last("LIMIT 1"));
            if (binding != null) {
                datasetId = binding.getDatasetId();
            }
        }
        if (datasetId != null) {
            sourceEligibilityService.assertEligible(datasetId);
        }
    }

    private boolean hasCycle(Long metricId, Long baseId) {
        if (metricId == null || baseId == null) {
            return false;
        }
        Set<Long> seen = new HashSet<>();
        Long current = baseId;
        while (current != null) {
            if (current.equals(metricId)) {
                return true;
            }
            if (!seen.add(current)) {
                return true;
            }
            SemMetric row = metricMapper.selectById(current);
            if (row == null || row.getBaseMetricId() == null) {
                return false;
            }
            current = row.getBaseMetricId();
        }
        return false;
    }

    public SemMetric requirePublishedBase(Long baseMetricId) {
        SemMetric base = metricMapper.selectOne(new LambdaQueryWrapper<SemMetric>()
                .eq(SemMetric::getId, baseMetricId)
                .eq(SemMetric::getStatus, SemanticStatus.PUBLISHED.name())
                .last("LIMIT 1"));
        if (base == null) {
            throw new BizException("基础指标不存在或未发布");
        }
        return base;
    }
}