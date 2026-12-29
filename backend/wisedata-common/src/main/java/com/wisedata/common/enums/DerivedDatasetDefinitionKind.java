package com.wisedata.common.enums;

public enum DerivedDatasetDefinitionKind {
    STRUCTURED_ETL,
    COMPILED_SQL,
    ASK_SNAPSHOT;

    public static DerivedDatasetDefinitionKind from(String raw) {
        if (raw == null || raw.isBlank()) {
            return STRUCTURED_ETL;
        }
        try {
            return DerivedDatasetDefinitionKind.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return STRUCTURED_ETL;
        }
    }
}