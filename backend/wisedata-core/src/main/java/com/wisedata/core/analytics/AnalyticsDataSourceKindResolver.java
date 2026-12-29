package com.wisedata.core.analytics;

import com.wisedata.common.enums.AnalyticsDataSourceKind;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import org.springframework.util.StringUtils;

public final class AnalyticsDataSourceKindResolver {

    private AnalyticsDataSourceKindResolver() {
    }

    public static AnalyticsDataSourceKind fromQuery(AnalyticsQuery query) {
        if (query == null) {
            return AnalyticsDataSourceKind.EXPLORE_DSL;
        }
        if (StringUtils.hasText(query.getExploreSqlOverride())) {
            return AnalyticsDataSourceKind.EXPLORE_SQL_OVERRIDE;
        }
        if (StringUtils.hasText(query.getMetricCode()) && !query.isExploreQuery()) {
            return AnalyticsDataSourceKind.PUBLISHED_METRIC;
        }
        return AnalyticsDataSourceKind.EXPLORE_DSL;
    }
}