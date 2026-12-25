package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.ExplorePlan;
import com.wisedata.core.config.AnalyticsProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Legacy 探索链：通用 ad_hoc 规则 + LLM 兜底。医药 demo 专用 planner 已移除，问数走 {@link AskCompilePipeline} 或本链通用路径。
 */
@Service
@RequiredArgsConstructor
public class LegacyExplorePlannerChain {

    private final AnalyticsProperties analyticsProperties;
    private final AdHocExplorePlanner adHocExplorePlanner;
    private final LlmExplorePlanner llmExplorePlanner;

    public Optional<ExplorePlan> tryPlan(String question, AnalyticsQuery previous) {
        if (!analyticsProperties.isLegacyExplorePlanners()) {
            AskExploreTraceLog.plannerSkip("legacy-chain", "legacyExplorePlanners=false");
            return Optional.empty();
        }
        Optional<ExplorePlan> explore = tracePlanner("ad_hoc", adHocExplorePlanner.tryPlan(question, previous));
        if (explore.isEmpty()) {
            explore = tracePlanner("llm", llmExplorePlanner.tryPlan(question, previous));
        }
        if (explore.isEmpty() && NaturalLanguageAskParser.looksLikeExploreShape(question)) {
            AskExploreTraceLog.planPhase("all-planners-miss", "explore-shaped questionLen="
                    + (question == null ? 0 : question.length()));
        }
        return explore;
    }

    private static Optional<ExplorePlan> tracePlanner(String name, Optional<ExplorePlan> result) {
        if (result.isPresent()) {
            AnalyticsQuery q = result.get().query();
            String sql = q.getExploreSqlOverride() != null ? q.getExploreSqlOverride() : "(compiled)";
            AskExploreTraceLog.plannerHit(name, q.getDatasetId(), q.getMetricCode(), sql);
            return result;
        }
        AskExploreTraceLog.plannerMiss(name, null);
        return Optional.empty();
    }
}