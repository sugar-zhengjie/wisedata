package com.wisedata.harness.orchestration;

import com.wisedata.harness.config.HarnessIntentProperties;

final class HarnessIntentTestSupport {

    private HarnessIntentTestSupport() {
    }

    static IntentRouter router() {
        HarnessIntentProperties props = new HarnessIntentProperties();
        return new IntentRouter(new AnalyticsIntentMatcher(props));
    }
}