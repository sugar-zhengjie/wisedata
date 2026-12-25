package com.wisedata.core.analytics.dto;

import java.util.Map;

/** 单次问数执行选项（不入仓 / 轻量模式等）。 */
public record AskRunOptions(
        boolean ephemeralAsk,
        String sessionId,
        Map<String, Object> sessionSlots) {

    public AskRunOptions {
        if (sessionSlots == null) {
            sessionSlots = Map.of();
        }
    }

    public static AskRunOptions none() {
        return new AskRunOptions(false, null, Map.of());
    }

    public static AskRunOptions ephemeral() {
        return new AskRunOptions(true, null, Map.of());
    }

    public AskRunOptions withSession(String sessionId, Map<String, Object> slots) {
        return new AskRunOptions(ephemeralAsk, sessionId, slots == null ? Map.of() : slots);
    }
}