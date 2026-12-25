package com.wisedata.harness.orchestration;

import com.wisedata.common.enums.AgentType;
import com.wisedata.harness.facade.AgentRequest;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class IntentRouterTest {

    private final IntentRouter router = HarnessIntentTestSupport.router();

    @Test
    void routesOdsToDwdCleaningBeforeAnalytics() {
        var intent = router.route(
                AgentRequest.builder().userMessage("请把 ODS 的 demographics 清洗到 DWD，过滤不合理日期").sessionId("s1").build(),
                Map.of());
        assertEquals(AgentType.ETL, intent.getAgentType());
    }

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

    @Test
    void routesEtlSubmitPhrase() {
        var intent = router.route(
                AgentRequest.builder().userMessage("确认口径 + 提交审批").sessionId("s1").build(),
                Map.of("activeFlowId", 4));
        assertEquals(AgentType.ETL, intent.getAgentType());
    }

    @Test
    void activeFlowIdDoesNotHijackAnalytics() {
        var intent = router.route(
                AgentRequest.builder().userMessage("SAE 受试者发生率分臂统计").sessionId("s1").build(),
                Map.of("activeFlowId", 4));
        assertEquals(AgentType.ANALYTICS, intent.getAgentType());
    }

    @Test
    void routesSmallTalkToOrchestrator() {
        var intent = router.route(AgentRequest.builder().userMessage("你好").sessionId("s1").build(), Map.of());
        assertEquals(AgentType.ORCHESTRATOR, intent.getAgentType());
    }

    @Test
    void greetingPlusAnalyticsStillAnalytics() {
        var intent = router.route(
                AgentRequest.builder().userMessage("你好，治疗组阳性受试者占比多少").sessionId("s1").build(),
                Map.of());
        assertEquals(AgentType.ANALYTICS, intent.getAgentType());
    }

    @Test
    void routesMeddraSocAeTop10QuestionToAnalytics() {
        var intent = router.route(
                AgentRequest.builder().userMessage(
                        "按 **MedDRA SOC**（`ae_soc`）汇总 AE 报告条数 Top 10，并分别给出治疗组与对照组计数。")
                        .sessionId("s1").build(),
                Map.of());
        assertEquals(AgentType.ANALYTICS, intent.getAgentType());
    }

    @Test
    void routesSubgroupMedianPfsToAnalytics() {
        var intent = router.route(
                AgentRequest.builder().userMessage(
                        "**AFP ≥400 ng/mL**（`afp_ge_400 = 1`）亚组中，两臂 **中位 PFS**"
                                + "（`pfs_time_months`、`pfs_event`）差异（描述性即可）。")
                        .sessionId("s1").build(),
                Map.of());
        assertEquals(AgentType.ANALYTICS, intent.getAgentType());
    }

    @Test
    void vagueMessageDefaultsToChatNotAnalytics() {
        var intent = router.route(
                AgentRequest.builder().userMessage("随便聊聊这个平台").sessionId("s1").build(),
                Map.of());
        assertEquals(AgentType.ORCHESTRATOR, intent.getAgentType());
    }
}