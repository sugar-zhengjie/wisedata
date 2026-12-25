package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.AskEvidencePack;
import com.wisedata.core.analytics.dto.AskFeasibilityOutcome;
import com.wisedata.core.analytics.dto.AskIntent;
import com.wisedata.core.warehouse.AnalyticsReadinessService;
import com.wisedata.core.warehouse.dto.AnalyticsReadinessDecision;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class AskFeasibilityService {

    private final AnalyticsReadinessService analyticsReadinessService;
    private final AnalyticsAskPreflightService preflightService;

    public FeasibilityResult assess(AskIntent intent, AskEvidencePack pack, AnalyticsQuery query, String ragQuery) {
        if (pack == null || !pack.hasSchemaSignal()) {
            if (query != null && query.getDatasetId() != null) {
                // plan 已指定数据集
            } else {
                return new FeasibilityResult(AskFeasibilityOutcome.MISSING_SCHEMA,
                        true, false, "未检索到相关数仓表或字段，请确认元数据已向量化登记。");
            }
        }
        if (intent != null && intent.isRequiresWarehouseHint()) {
            return new FeasibilityResult(AskFeasibilityOutcome.NEEDS_WAREHOUSE,
                    false, true, "需要先建设/入仓数仓分层后再回答。");
        }
        String question = intent != null && StringUtils.hasText(intent.getNormalizedQuestion())
                ? intent.getNormalizedQuestion()
                : pack.getOriginalQuestion();
        AnalyticsReadinessDecision decision = analyticsReadinessService.evaluate(
                question, ragQuery == null ? question : ragQuery);
        if (decision.getOutcome() == AnalyticsReadinessDecision.Outcome.PROCEED) {
            var dq = preflightService.check(query == null ? null : query.getDatasetId());
            if ("BLOCK".equals(dq.status())) {
                return new FeasibilityResult(AskFeasibilityOutcome.LAYER_NOT_READY,
                        true, false, String.join("；", dq.messages()));
            }
            return FeasibilityResult.ok();
        }
        if (query != null && query.isExploreQuery()) {
            return FeasibilityResult.ok();
        }
        return new FeasibilityResult(AskFeasibilityOutcome.NEEDS_WAREHOUSE,
                false, true, "数据分层未就绪，可选择入仓后重试。");
    }

    public record FeasibilityResult(
            AskFeasibilityOutcome outcome,
            boolean clarify,
            boolean requiresWarehouse,
            String message) {

        public static FeasibilityResult ok() {
            return new FeasibilityResult(AskFeasibilityOutcome.OK, false, false, null);
        }
    }
}