package com.wisedata.core.analytics.dto;

import com.wisedata.core.analytics.NaturalLanguageAskParser;

import java.util.List;

/** 探索问数：可执行查询 + 用于语义层自动登记的口径种子 */
public record ExplorePlan(AnalyticsQuery query, CatalogSeed catalog) {

    public record CatalogSeed(
            Long datasetId,
            String question,
            List<DimSeed> dimensions,
            List<MeasureSeed> measures,
            List<AnalyticsFilter> filters) {
    }

    public record DimSeed(String label, String columnName) {
    }

    public record MeasureSeed(
            NaturalLanguageAskParser.ParsedMeasure spec,
            String sqlExpr,
            String bindingColumn) {
    }
}