package com.wisedata.core.analytics.dto;

import lombok.Data;

@Data
public class AnalyticsFilter {
    private String column;
    private String op;
    private String value;

    public AnalyticsFilter copy() {
        AnalyticsFilter copy = new AnalyticsFilter();
        copy.column = column;
        copy.op = op;
        copy.value = value;
        return copy;
    }
}
