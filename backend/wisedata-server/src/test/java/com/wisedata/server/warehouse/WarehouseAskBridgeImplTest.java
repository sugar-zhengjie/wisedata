package com.wisedata.server.warehouse;

import com.wisedata.harness.config.HarnessIntentProperties;
import com.wisedata.harness.orchestration.AnalyticsIntentMatcher;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WarehouseAskBridgeImplTest {

    private final AnalyticsIntentMatcher analyticsIntentMatcher =
            new AnalyticsIntentMatcher(new HarnessIntentProperties());
    private final WarehouseAskBridgeImpl bridge =
            new WarehouseAskBridgeImpl(null, analyticsIntentMatcher);

    @Test
    void doesNotBridgePharmaStratifiedAsk() {
        String q = "在治疗组中，生物标志物基线阳性受试者占比，并按 ECOG 0–1 vs ≥2 分层展示。";
        assertThat(bridge.supports(q)).isFalse();
    }

    @Test
    void bridgesExplicitWarehouseAsk() {
        assertThat(bridge.supports("请帮我建仓并清洗 ODS")).isTrue();
    }
}