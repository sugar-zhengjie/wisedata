package com.wisedata.common.enums;

public enum MetricType {
    ATOMIC,
    DERIVED,
    COMPOSITE;

    public static MetricType from(String raw) {
        if (raw == null || raw.isBlank()) {
            return ATOMIC;
        }
        try {
            return MetricType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return ATOMIC;
        }
    }
}