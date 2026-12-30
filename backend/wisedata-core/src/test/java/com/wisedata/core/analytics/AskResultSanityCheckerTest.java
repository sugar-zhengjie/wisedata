package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AskResultSanityCheckerTest {

    private final AskResultSanityChecker checker = new AskResultSanityChecker();

    @Test
    void flagsEmptyResult() {
        AnalyticsExecution ex = new AnalyticsExecution();
        ex.setSuccess(true);
        ex.setRowCount(0);
        ex.setQuery(new AnalyticsQuery());
        assertThat(checker.check(ex)).isPresent();
        assertThat(checker.check(ex).orElseThrow().ruleId()).isEqualTo("empty_result");
    }
}