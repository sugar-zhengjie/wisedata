package com.wisedata.harness.orchestration;

import com.wisedata.harness.facade.AgentRequest;
import com.wisedata.harness.facade.AgentResponse;

import java.util.Optional;

/**
 * 问数路由前的领域规划器：评估分层就绪度，不足时返回建仓/ETL 计划而非直接预览。
 */
public interface AnalyticsDispatchPlanner {

    boolean appliesTo(RoutedIntent routed);

    /**
     * @return 非空则中断流水线并直接返回；空表示继续 Analytics Facade。
     */
    Optional<AgentResponse> beforeAnalytics(AgentRequest request, RoutedIntent routed);
}