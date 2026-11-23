package com.wisedata.harness.orchestration;

import com.wisedata.common.enums.AgentType;
import com.wisedata.harness.facade.AgentRequest;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class IntentRouterTest {

    private final IntentRouter router = new IntentRouter();

    @Test
    void routesEtlKeywords() {
        var intent = router.route(AgentRequest.builder().userMessage("运行 etl 清洗流程").sessionId("s1").build(), Map.of());
        assertEquals(AgentType.ETL, intent.getAgentType());
    }

    @Test
    void routesAnalyticsKeywords() {
        var intent = router.route(AgentRequest.builder().userMessage("销售额趋势是多少").sessionId("s1").build(), Map.of());
        assertEquals(AgentType.ANALYTICS, intent.getAgentType());
    }
}