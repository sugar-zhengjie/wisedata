package com.wisedata.core.analytics;

import com.wisedata.common.enums.AnalyticsDegradeCode;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AskExecuteRetrySupportTest {

    @Test
    void retriableOnSqlFailure() {
        AnalyticsExecution ex = new AnalyticsExecution();
        ex.setSuccess(false);
        ex.setClarify(false);
        ex.setMessage("Unknown column 'x'");
        assertThat(AskExecuteRetrySupport.isRetriable(ex)).isTrue();
    }

    @Test
    void notRetriableOnCrossProject() {
        AnalyticsExecution ex = new AnalyticsExecution();
        ex.setSuccess(false);
        ex.setDegradeCode(AnalyticsDegradeCode.CROSS_PROJECT);
        ex.setMessage("blocked");
        assertThat(AskExecuteRetrySupport.isRetriable(ex)).isFalse();
    }
}