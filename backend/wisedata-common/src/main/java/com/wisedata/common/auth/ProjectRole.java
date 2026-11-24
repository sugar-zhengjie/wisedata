package com.wisedata.common.auth;

import java.util.Locale;

public enum ProjectRole {
    OWNER,
    DEVELOPER,
    APPROVER,
    ANALYST,
    VIEWER;

    public static ProjectRole from(String code) {
        if (code == null || code.isBlank()) {
            return VIEWER;
        }
        return ProjectRole.valueOf(code.trim().toUpperCase(Locale.ROOT));
    }
}