package com.wisedata.harness.orchestration;

import com.wisedata.harness.config.HarnessIntentProperties;

final class HarnessIntentTestSupport {

    private HarnessIntentTestSupport() {
    }

    static IntentRouter router() {
        HarnessIntentProperties props = new HarnessIntentProperties();
        props.getAnalyticsKeywords().addAll(java.util.List.of("占比", "受试者", "销售额", "趋势"));
        return new IntentRouter(new AnalyticsIntentMatcher(props));
    }
}