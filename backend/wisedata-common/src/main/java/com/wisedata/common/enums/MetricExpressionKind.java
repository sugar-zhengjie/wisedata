package com.wisedata.common.enums;

public enum MetricExpressionKind {
    SQL_AGG,
    COMPOSE,
    WINDOW,
    COLUMN;

    public static MetricExpressionKind from(String raw) {
        if (raw == null || raw.isBlank()) {
            return SQL_AGG;
        }
        try {
            return MetricExpressionKind.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return SQL_AGG;
        }
    }
}