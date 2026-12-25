package com.wisedata.core.analytics.dto;

import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class AskIntent {
    AskIntentKind kind;
    String normalizedQuestion;
    boolean requiresWarehouseHint;
    double confidence;

    public static AskIntent analyticsDefault(String question) {
        return AskIntent.builder()
                .kind(AskIntentKind.ANALYTICS_QUERY)
                .normalizedQuestion(question)
                .requiresWarehouseHint(false)
                .confidence(0.7)
                .build();
    }
}