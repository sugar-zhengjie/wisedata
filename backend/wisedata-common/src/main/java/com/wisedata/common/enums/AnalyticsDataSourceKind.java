package com.wisedata.common.enums;

/**
 * 问数/BI 组件数据来源，对标 DataBuddy「指标优先 → 否则 SQL」展示标签。
 */
public enum AnalyticsDataSourceKind {
    PUBLISHED_METRIC,
    EXPLORE_DSL,
    EXPLORE_SQL_OVERRIDE
}