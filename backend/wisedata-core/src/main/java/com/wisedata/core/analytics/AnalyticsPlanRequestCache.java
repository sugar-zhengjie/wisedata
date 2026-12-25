package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AnalyticsExecution;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.Map;

/** 单次 HTTP 调度线程内 plan(question) 去重，避免 Harness 规划器与 Agent 重复跑探索链/LLM。 */
public final class AnalyticsPlanRequestCache {

    private static final ThreadLocal<Map<String, AnalyticsExecution>> BY_QUESTION =
            ThreadLocal.withInitial(HashMap::new);

    private AnalyticsPlanRequestCache() {
    }

    public static AnalyticsExecution getIfPresent(String question) {
        if (!StringUtils.hasText(question)) {
            return null;
        }
        return BY_QUESTION.get().get(question.trim());
    }

    public static void put(String question, AnalyticsExecution execution) {
        if (!StringUtils.hasText(question) || execution == null) {
            return;
        }
        BY_QUESTION.get().put(question.trim(), execution);
    }

    public static void clear() {
        BY_QUESTION.remove();
    }
}