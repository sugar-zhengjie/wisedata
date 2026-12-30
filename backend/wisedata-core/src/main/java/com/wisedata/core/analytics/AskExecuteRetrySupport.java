package com.wisedata.core.analytics;

import com.wisedata.common.enums.AnalyticsDegradeCode;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import org.springframework.util.StringUtils;

/**
 * 判断问数 SQL 执行失败是否可自动回 plan 重试。
 */
public final class AskExecuteRetrySupport {

    private AskExecuteRetrySupport() {
    }

    public static boolean isRetriable(AnalyticsExecution executed) {
        if (executed == null || executed.isClarify() || executed.isSuccess()) {
            return false;
        }
        if (executed.isRequiresWarehouse()) {
            return false;
        }
        if (executed.getDegradeCode() == AnalyticsDegradeCode.CROSS_PROJECT) {
            return false;
        }
        return StringUtils.hasText(executed.getMessage()) || executed.getQuery() != null;
    }
}