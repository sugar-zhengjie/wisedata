package com.wisedata.core.analytics.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class DashboardFilter {
    private String timeStart;
    private String timeEnd;
    private List<AnalyticsFilter> filters = new ArrayList<>();

    public static AnalyticsQuery merge(AnalyticsQuery base, DashboardFilter shared) {
        AnalyticsQuery query = base == null ? new AnalyticsQuery() : base.copy();
        if (shared == null) {
            return query;
        }
        if (shared.timeStart != null && !shared.timeStart.isBlank()) {
            query.setTimeStart(shared.timeStart);
        }
        if (shared.timeEnd != null && !shared.timeEnd.isBlank()) {
            query.setTimeEnd(shared.timeEnd);
        }
        if (shared.filters != null) {
            for (AnalyticsFilter incoming : shared.filters) {
                if (incoming == null || incoming.getColumn() == null) {
                    continue;
                }
                query.getFilters().removeIf(existing -> incoming.getColumn().equals(existing.getColumn()));
                query.getFilters().add(incoming.copy());
            }
        }
        return query;
    }
}
