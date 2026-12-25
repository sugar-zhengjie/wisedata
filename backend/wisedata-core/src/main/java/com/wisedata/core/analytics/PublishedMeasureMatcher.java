package com.wisedata.core.analytics;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.core.entity.SemBinding;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.SemBindingMapper;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

final class PublishedMeasureMatcher {

    private PublishedMeasureMatcher() {
    }

    static Optional<SemMetric> match(NaturalLanguageAskParser.ParsedMeasure spec,
                                     List<SemMetric> published,
                                     Long datasetId,
                                     SemBindingMapper bindingMapper) {
        if (spec == null || published == null || datasetId == null) {
            return Optional.empty();
        }
        for (SemMetric metric : published) {
            if (!boundOnDataset(metric.getId(), datasetId, bindingMapper)) {
                continue;
            }
            if (spec.key().equalsIgnoreCase(metric.getCode())) {
                return Optional.of(metric);
            }
        }
        for (SemMetric metric : published) {
            if (!boundOnDataset(metric.getId(), datasetId, bindingMapper)) {
                continue;
            }
            if (kindMatches(metric, spec.kind())) {
                return Optional.of(metric);
            }
        }
        return Optional.empty();
    }

    private static boolean boundOnDataset(Long metricId, Long datasetId, SemBindingMapper bindingMapper) {
        if (bindingMapper == null) {
            return true;
        }
        Long count = bindingMapper.selectCount(new LambdaQueryWrapper<SemBinding>()
                .eq(SemBinding::getLogicalType, "METRIC")
                .eq(SemBinding::getLogicalId, metricId)
                .eq(SemBinding::getDatasetId, datasetId));
        return count != null && count > 0;
    }

    private static boolean kindMatches(SemMetric metric, NaturalLanguageAskParser.MeasureKind kind) {
        String name = metric.getName() == null ? "" : metric.getName();
        String formula = metric.getFormula() == null ? "" : metric.getFormula().toUpperCase(Locale.ROOT);
        return switch (kind) {
            case COUNT_DISTINCT_SUBJECT -> (name.contains("入组") || name.contains("随机") || name.contains("人数"))
                    && formula.contains("COUNT") && formula.contains("DISTINCT");
            case AVG_AGE -> (name.contains("年龄") || formula.contains("AGE"))
                    && formula.contains("AVG");
            case AVG_BMI -> (name.toUpperCase(Locale.ROOT).contains("BMI") || formula.contains("BMI"))
                    && formula.contains("AVG");
            case BIOMARKER_POSITIVE_SHARE -> false;
            case COUNT_EVENT_ROWS -> (name.contains("AE") || name.contains("不良"))
                    && formula.contains("COUNT");
            case EVENT_FLAG_SHARE -> false;
            case OTHER -> false;
        };
    }

    static String formulaOrNull(SemMetric metric) {
        if (metric == null || !StringUtils.hasText(metric.getFormula())) {
            return null;
        }
        return metric.getFormula().trim();
    }
}