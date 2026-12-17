package com.wisedata.core.analytics.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class AnalyticsQuery {
    private Long metricId;
    private String metricCode;
    private String metricName;
    private Long datasetId;
    private List<String> dimensions = new ArrayList<>();
    private List<AnalyticsFilter> filters = new ArrayList<>();
    private String timeColumn;
    private String timeGrain;
    private String timeStart;
    private String timeEnd;
    private String comparison;
    private String chartType;
    private String seriesField;
    private String sort;
    private Integer limit;
    private String question;

    public AnalyticsQuery copy() {
        AnalyticsQuery copy = new AnalyticsQuery();
        copy.metricId = metricId;
        copy.metricCode = metricCode;
        copy.metricName = metricName;
        copy.datasetId = datasetId;
        copy.dimensions = dimensions == null ? new ArrayList<>() : new ArrayList<>(dimensions);
        copy.filters = new ArrayList<>();
        if (filters != null) {
            for (AnalyticsFilter filter : filters) {
                copy.filters.add(filter.copy());
            }
        }
        copy.timeColumn = timeColumn;
        copy.timeGrain = timeGrain;
        copy.timeStart = timeStart;
        copy.timeEnd = timeEnd;
        copy.comparison = comparison;
        copy.chartType = chartType;
        copy.seriesField = seriesField;
        copy.sort = sort;
        copy.limit = limit;
        copy.question = question;
        return copy;
    }
}
