package com.wisedata.common.enums;

public enum AgentType {
    ORCHESTRATOR,
    ETL,
    ANALYTICS,
    SEMANTIC,
    CATALOG,
    GOVERNANCE,
    MULTIMODAL;

    public static AgentType from(String value) {
        if (value == null || value.isBlank()) {
            return ORCHESTRATOR;
        }
        return AgentType.valueOf(value.trim().toUpperCase());
    }
}