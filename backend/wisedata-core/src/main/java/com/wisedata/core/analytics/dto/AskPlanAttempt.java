package com.wisedata.core.analytics.dto;

import java.util.Optional;

/** LLM Plan 单次尝试结果（供管线诊断，不含规则兜底语义）。 */
public record AskPlanAttempt(Optional<AnalyticsQuery> query, Status status, String detail) {

    public enum Status {
        OK,
        SKIPPED_DISABLED,
        SKIPPED_POLICY,
        TIMEOUT,
        LLM_ERROR,
        JSON_EMPTY
    }

    public static AskPlanAttempt ok(AnalyticsQuery query) {
        return new AskPlanAttempt(Optional.of(query), Status.OK, null);
    }

    public static AskPlanAttempt fail(Status status, String detail) {
        return new AskPlanAttempt(Optional.empty(), status, detail);
    }
}