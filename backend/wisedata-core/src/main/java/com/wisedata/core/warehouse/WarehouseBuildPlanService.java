package com.wisedata.core.warehouse;

import com.wisedata.core.warehouse.dto.AnalyticsReadinessDecision;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 纯规划：产出建仓计划，不触发 ETL 或工作流。 */
@Service
@RequiredArgsConstructor
public class WarehouseBuildPlanService {

    private final AnalyticsReadinessService analyticsReadinessService;

    public WarehouseBuildPlan planForQuestion(String userMessage, String ragSearchQuery) {
        AnalyticsReadinessDecision decision = analyticsReadinessService.evaluate(userMessage, ragSearchQuery);
        return decision.getPlan();
    }

    public AnalyticsReadinessDecision evaluate(String userMessage, String ragSearchQuery) {
        return analyticsReadinessService.evaluate(userMessage, ragSearchQuery);
    }
}