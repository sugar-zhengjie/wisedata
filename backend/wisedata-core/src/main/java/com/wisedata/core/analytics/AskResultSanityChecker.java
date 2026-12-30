package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AnalyticsExecution;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 执行成功后的轻量结果质检（无 LLM）。
 */
@Component
public class AskResultSanityChecker {

    public Optional<SanityFinding> check(AnalyticsExecution execution) {
        if (execution == null || !execution.isSuccess() || execution.isClarify()) {
            return Optional.empty();
        }
        if (execution.getQuery() == null) {
            return Optional.empty();
        }
        if (execution.getRowCount() == 0) {
            return Optional.of(new SanityFinding(
                    "empty_result",
                    "查询成功但返回 0 行，请确认筛选条件、时间范围或表是否选对。"));
        }
        return Optional.empty();
    }

    public record SanityFinding(String ruleId, String userHint) {

        public Map<String, Object> toPayload() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("ruleId", ruleId);
            m.put("userHint", userHint);
            return m;
        }
    }
}