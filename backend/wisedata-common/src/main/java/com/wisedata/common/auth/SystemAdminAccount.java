package com.wisedata.common.auth;

import java.util.Locale;

/**
 * 内置系统最高权限账号（与 wisedata.security.default-admin-username 一致，默认 admin）。
 */
public final class SystemAdminAccount {

    public static final String USERNAME = "admin";

    private SystemAdminAccount() {
    }

    public static boolean isSystemAdminUsername(String username) {
        return username != null && USERNAME.equals(username.trim().toLowerCase(Locale.ROOT));
    }
}