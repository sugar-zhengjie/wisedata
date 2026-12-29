package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AnalyticsExecution;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class AskClarifyPayload {

    private AskClarifyPayload() {
    }

    public static Map<String, Object> forEvent(String message, List<String> candidates, AnalyticsExecution execution) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("message", message);
        payload.put("candidates", candidates == null ? List.of() : candidates);
        if (execution != null) {
            if (execution.getClarifyCategory() != null) {
                payload.put("clarifyCategory", execution.getClarifyCategory());
            }
            if (execution.getClarifySecondaryCategory() != null) {
                payload.put("clarifySecondaryCategory", execution.getClarifySecondaryCategory());
            }
            if (execution.getClarifyPrimaryMessage() != null) {
                payload.put("clarifyPrimaryMessage", execution.getClarifyPrimaryMessage());
            }
            if (execution.getClarifySecondaryMessage() != null) {
                payload.put("clarifySecondaryMessage", execution.getClarifySecondaryMessage());
            }
        }
        payload.put("reason", execution != null && execution.getClarifyCategory() != null
                ? "ask_compile_" + execution.getClarifyCategory().toLowerCase()
                : "metric_not_matched");
        return payload;
    }
}