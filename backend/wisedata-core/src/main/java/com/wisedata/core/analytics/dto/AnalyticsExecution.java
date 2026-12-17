package com.wisedata.core.analytics.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Data
public class AnalyticsExecution {
    private boolean success;
    private boolean clarify;
    private boolean markVerified;
    private String message;
    private List<String> candidates = new ArrayList<>();
    private AnalyticsQuery query;
    private String sql;
    private String compareSql;
    private int rowCount;
    private ChartSpec chart;
    private Map<String, Object> insight = new LinkedHashMap<>();
    private String narrative;
    private AnalyticsDegradeCode degradeCode = AnalyticsDegradeCode.NONE;
    private String userMessage;
    private boolean rowPoliciesApplied;
}
