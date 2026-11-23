package com.wisedata.common.context;

public final class ProjectAuthContextHolder {

    private static final ThreadLocal<ProjectAuthContext> CTX = new ThreadLocal<>();

    private ProjectAuthContextHolder() {
    }

    public static void set(ProjectAuthContext ctx) {
        CTX.set(ctx);
    }

    public static ProjectAuthContext get() {
        return CTX.get();
    }

    public static boolean hasPermission(String permission) {
        ProjectAuthContext ctx = CTX.get();
        return ctx != null && ctx.permissions() != null && ctx.permissions().contains(permission);
    }

    public static void clear() {
        CTX.remove();
    }
}