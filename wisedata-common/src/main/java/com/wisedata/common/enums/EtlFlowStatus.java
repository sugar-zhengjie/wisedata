package com.wisedata.common.enums;

public enum EtlFlowStatus {
    DRAFT,
    SUBMITTED,
    PENDING_APPROVAL,
    APPROVED,
    REJECTED;

    public static EtlFlowStatus from(String value) {
        if (value == null || value.isBlank()) {
            return DRAFT;
        }
        return EtlFlowStatus.valueOf(value.trim().toUpperCase());
    }
}