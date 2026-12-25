package com.wisedata.core.analytics.dto;

import lombok.Data;

/** 探索问数：不依赖已发布指标时的 SELECT 聚合表达式 */
@Data
public class AdHocMeasure {
    private String alias;
    private String sqlExpr;
    private String label;

    public AdHocMeasure copy() {
        AdHocMeasure c = new AdHocMeasure();
        c.alias = alias;
        c.sqlExpr = sqlExpr;
        c.label = label;
        return c;
    }
}