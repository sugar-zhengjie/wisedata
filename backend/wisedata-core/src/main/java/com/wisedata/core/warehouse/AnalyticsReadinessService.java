package com.wisedata.core.warehouse;

import com.wisedata.core.warehouse.dto.AnalyticsReadinessDecision;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AnalyticsReadinessService {

    private final WarehouseReuseService warehouseReuseService;

    public AnalyticsReadinessDecision evaluate(String userMessage, String ragSearchQuery) {
        WarehouseBuildPlan plan = warehouseReuseService.plan(userMessage, ragSearchQuery);
        if ("CLARIFY".equalsIgnoreCase(plan.getAction()) || plan.isNeedClarify()) {
            return AnalyticsReadinessDecision.builder()
                    .outcome(AnalyticsReadinessDecision.Outcome.CLARIFY)
                    .plan(plan)
                    .build();
        }
        if ("REUSE".equalsIgnoreCase(plan.getAction())) {
            return AnalyticsReadinessDecision.builder()
                    .outcome(AnalyticsReadinessDecision.Outcome.PROCEED)
                    .plan(plan)
                    .preferredDatasetId(plan.getStartDatasetId())
                    .build();
        }
        if ("PARTIAL".equalsIgnoreCase(plan.getAction())) {
            if (plan.getStartDatasetId() != null && !plan.isNeedClarify()) {
                return AnalyticsReadinessDecision.builder()
                        .outcome(AnalyticsReadinessDecision.Outcome.PROCEED)
                        .plan(plan)
                        .preferredDatasetId(plan.getStartDatasetId())
                        .build();
            }
            return AnalyticsReadinessDecision.builder()
                    .outcome(AnalyticsReadinessDecision.Outcome.NEED_BUILD)
                    .plan(plan)
                    .build();
        }
        if ("FULL".equalsIgnoreCase(plan.getAction())) {
            return AnalyticsReadinessDecision.builder()
                    .outcome(AnalyticsReadinessDecision.Outcome.NEED_BUILD)
                    .plan(plan)
                    .build();
        }
        return AnalyticsReadinessDecision.builder()
                .outcome(AnalyticsReadinessDecision.Outcome.PROCEED)
                .plan(plan)
                .preferredDatasetId(plan.getStartDatasetId())
                .build();
    }
}