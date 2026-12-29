package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.AskEvidencePack;
import com.wisedata.core.config.AnalyticsProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Plan 之后优先选用已发布指标，减少不必要的 explore SQL。
 */
@Service
@RequiredArgsConstructor
public class MetricFirstPlanner {

    private final AnalyticsProperties analyticsProperties;

    public AnalyticsQuery apply(AnalyticsQuery query, AskEvidencePack pack, String question) {
        if (query == null || !analyticsProperties.isAskMetricFirstEnabled()) {
            return query;
        }
        if (StringUtils.hasText(query.getExploreSqlOverride())) {
            return query;
        }
        if (StringUtils.hasText(query.getMetricCode()) && !query.isExploreQuery()) {
            return query;
        }
        List<AnalyticsSlotFiller.MetricHint> hints = pack != null && pack.getMetricHints() != null
                ? pack.getMetricHints()
                : List.of();
        if (hints.isEmpty()) {
            return query;
        }
        String text = question == null ? "" : question;
        List<AnalyticsSlotFiller.MetricHint> hits = matchMetrics(text, hints);
        if (hits.isEmpty() && StringUtils.hasText(query.getMetricCode())) {
            for (AnalyticsSlotFiller.MetricHint h : hints) {
                if (h.code() != null && h.code().equalsIgnoreCase(query.getMetricCode())) {
                    hits = List.of(h);
                    break;
                }
            }
        }
        if (hits.isEmpty()) {
            return query;
        }
        AnalyticsSlotFiller.MetricHint best = hits.getFirst();
        query.setMetricCode(best.code());
        query.setMetricName(best.name());
        query.setExploreQuery(false);
        query.setExploreSqlOverride(null);
        if (query.getAdHocMeasures() != null) {
            query.setAdHocMeasures(new ArrayList<>());
        }
        AskExploreTraceLog.pipeline("metric-first", "metricCode=" + best.code());
        return query;
    }

    static List<AnalyticsSlotFiller.MetricHint> matchMetrics(String question, List<AnalyticsSlotFiller.MetricHint> metrics) {
        List<AnalyticsSlotFiller.MetricHint> hits = new ArrayList<>();
        if (metrics == null || question == null) {
            return hits;
        }
        String q = question.toLowerCase();
        for (AnalyticsSlotFiller.MetricHint metric : metrics) {
            if (metric == null) {
                continue;
            }
            if (contains(q, metric.name()) || contains(q, metric.code())) {
                hits.add(metric);
            }
        }
        return hits;
    }

    private static boolean contains(String questionLower, String token) {
        if (!StringUtils.hasText(token)) {
            return false;
        }
        return questionLower.contains(token.toLowerCase());
    }
}