package com.wisedata.core.analytics.dto;

import lombok.Builder;
import lombok.Value;

import java.util.Map;

@Value
@Builder
public class AskCompileContext {
    String question;
    AnalyticsQuery previous;
    AskRunOptions options;

    public AskRunOptions optionsOrNone() {
        return options == null ? AskRunOptions.none() : options;
    }

    public Map<String, Object> sessionSlots() {
        return optionsOrNone().sessionSlots();
    }

    public String sessionId() {
        return optionsOrNone().sessionId();
    }
}