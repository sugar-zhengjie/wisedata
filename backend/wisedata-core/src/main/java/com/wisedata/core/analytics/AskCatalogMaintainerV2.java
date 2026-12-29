package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AdHocMeasure;
import com.wisedata.core.analytics.NaturalLanguageAskParser;
import com.wisedata.core.analytics.dto.AnalyticsFilter;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.ExplorePlan;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.config.SemanticProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AskCatalogMaintainerV2 {

    private final AnalyticsProperties analyticsProperties;
    private final SemanticProperties semanticProperties;
    private final AskSemanticCatalogMaintainer legacyMaintainer;

    public AskSemanticCatalogMaintainer.MaintenanceReport maintainFromQuery(String question, AnalyticsQuery query) {
        if (!analyticsProperties.isAutoMaintainSemanticFromAsk()
                || !semanticProperties.isAskV2CatalogMaintain()
                || query == null
                || query.isEphemeralAsk()) {
            return AskSemanticCatalogMaintainer.MaintenanceReport.empty();
        }
        if (StringUtils.hasText(query.getMetricCode()) && !query.isExploreQuery()) {
            return AskSemanticCatalogMaintainer.MaintenanceReport.empty();
        }
        ExplorePlan.CatalogSeed seed = toCatalogSeed(question, query);
        if (seed == null) {
            return AskSemanticCatalogMaintainer.MaintenanceReport.empty();
        }
        return legacyMaintainer.maintain(seed);
    }

    private ExplorePlan.CatalogSeed toCatalogSeed(String question, AnalyticsQuery query) {
        if (query.getDatasetId() == null) {
            return null;
        }
        List<ExplorePlan.DimSeed> dims = new ArrayList<>();
        if (query.getDimensions() != null) {
            for (String dim : query.getDimensions()) {
                dims.add(new ExplorePlan.DimSeed(dim, dim));
            }
        }
        List<ExplorePlan.MeasureSeed> measures = new ArrayList<>();
        if (query.getAdHocMeasures() != null) {
            for (AdHocMeasure m : query.getAdHocMeasures()) {
                if (m == null || !StringUtils.hasText(m.getSqlExpr())) {
                    continue;
                }
                String alias = StringUtils.hasText(m.getAlias()) ? m.getAlias() : m.getLabel();
                measures.add(new ExplorePlan.MeasureSeed(
                        new NaturalLanguageAskParser.ParsedMeasure(alias, m.getLabel(),
                                NaturalLanguageAskParser.MeasureKind.OTHER),
                        m.getSqlExpr(),
                        alias));
            }
        }
        if (measures.isEmpty() && !StringUtils.hasText(query.getExploreSqlOverride())) {
            return null;
        }
        if (measures.isEmpty() && StringUtils.hasText(query.getExploreSqlOverride())) {
            measures.add(new ExplorePlan.MeasureSeed(
                    new NaturalLanguageAskParser.ParsedMeasure("explore", "探索指标",
                            NaturalLanguageAskParser.MeasureKind.COUNT_ROWS),
                    "COUNT(*)",
                    "explore"));
        }
        List<AnalyticsFilter> filters = query.getFilters() != null ? query.getFilters() : List.of();
        return new ExplorePlan.CatalogSeed(query.getDatasetId(), question, dims, measures, filters);
    }
}