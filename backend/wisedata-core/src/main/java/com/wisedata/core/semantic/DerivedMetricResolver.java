package com.wisedata.core.semantic;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.enums.MetricType;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.analytics.dto.AnalyticsFilter;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.entity.SemMetric;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class DerivedMetricResolver {

    private final MetricModelValidator metricModelValidator;
    private final ObjectMapper objectMapper;

    public ResolvedMetric resolve(SemMetric published) {
        if (published == null) {
            throw new BizException("metric not found");
        }
        if (MetricType.from(published.getMetricType()) != MetricType.DERIVED) {
            List<AnalyticsFilter> modifiers = parseModifiers(published.getModifierJson());
            return new ResolvedMetric(published, modifiers, grainFrom(null, published.getPreferredGrain()));
        }
        SemMetric base = metricModelValidator.requirePublishedBase(published.getBaseMetricId());
        List<AnalyticsFilter> modifiers = parseModifiers(published.getModifierJson());
        String grain = grainFrom(published.getTimePeriod(), published.getPreferredGrain());
        return new ResolvedMetric(base, modifiers, grain);
    }

    public void applyToQuery(SemMetric surface, ResolvedMetric resolved, AnalyticsQuery query) {
        query.setMetricCode(surface.getCode());
        query.setMetricName(surface.getName());
        query.setMetricId(surface.getId());
        if (resolved.timeGrain() != null && (query.getTimeGrain() == null || query.getTimeGrain().isBlank())) {
            query.setTimeGrain(resolved.timeGrain());
        }
        if (query.getFilters() == null) {
            query.setFilters(new ArrayList<>());
        }
        for (AnalyticsFilter filter : resolved.modifierFilters()) {
            query.getFilters().removeIf(existing -> filter.getColumn() != null && filter.getColumn().equals(existing.getColumn()));
            query.getFilters().add(filter);
        }
    }

    private List<AnalyticsFilter> parseModifiers(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<AnalyticsFilter>>() {});
        } catch (Exception ex) {
            throw new BizException("modifier_json 格式无效");
        }
    }

    private static String grainFrom(String timePeriod, String preferred) {
        if (preferred != null && !preferred.isBlank()) {
            return preferred.trim().toLowerCase(Locale.ROOT);
        }
        if (timePeriod == null || timePeriod.isBlank()) {
            return null;
        }
        return switch (timePeriod.trim().toUpperCase(Locale.ROOT)) {
            case "DAY" -> "day";
            case "WEEK" -> "week";
            case "MONTH" -> "month";
            case "QUARTER" -> "quarter";
            case "YEAR" -> "year";
            default -> timePeriod.trim().toLowerCase(Locale.ROOT);
        };
    }

    public record ResolvedMetric(SemMetric physicalMetric, List<AnalyticsFilter> modifierFilters, String timeGrain) {
    }
}