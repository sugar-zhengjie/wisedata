package com.wisedata.core.analytics.dto;

import com.wisedata.common.enums.AnalyticsDegradeCode;
import lombok.Data;

@Data
public class CompileOutcome {
    private boolean ok;
    private String message;
    private String sql;
    private String compareSql;
    private AnalyticsQuery query;
    private AnalyticsDegradeCode degradeCode = AnalyticsDegradeCode.NONE;
    private boolean rowPoliciesApplied;
    private boolean mandatoryFilterApplied;

    public static CompileOutcome success(AnalyticsQuery query, String sql, String compareSql) {
        CompileOutcome outcome = new CompileOutcome();
        outcome.ok = true;
        outcome.query = query;
        outcome.sql = sql;
        outcome.compareSql = compareSql;
        return outcome;
    }

    public static CompileOutcome fail(String message) {
        CompileOutcome outcome = new CompileOutcome();
        outcome.ok = false;
        outcome.message = message;
        return outcome;
    }

    public static CompileOutcome failCrossProject(String message) {
        CompileOutcome outcome = fail(message);
        outcome.degradeCode = AnalyticsDegradeCode.CROSS_PROJECT;
        return outcome;
    }
}
