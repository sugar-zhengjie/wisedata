package com.wisedata.common.enums;

/** 问数结果降级原因（空结果、限流、跨项目等）。 */
public enum AnalyticsDegradeCode {
    NONE,
    CROSS_PROJECT,
    POLICY_EMPTY,
    ROW_LIMIT,
    QUERY_TIMEOUT,
    DATA_QUALITY
}