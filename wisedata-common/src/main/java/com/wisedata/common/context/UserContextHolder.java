package com.wisedata.common.context;

public final class UserContextHolder {

    private static final ThreadLocal<UserContext> CTX = new ThreadLocal<>();

    private UserContextHolder() {
    }

    public static void set(UserContext ctx) {
        CTX.set(ctx);
    }

    public static UserContext get() {
        return CTX.get();
    }

    public static Long requireUserId() {
        UserContext ctx = CTX.get();
        if (ctx == null || ctx.userId() == null) {
            throw new IllegalStateException("no authenticated user in context");
        }
        return ctx.userId();
    }

    public static String currentUsername() {
        UserContext ctx = CTX.get();
        return ctx != null ? ctx.username() : null;
    }

    public static boolean isPlatformAdmin() {
        UserContext ctx = CTX.get();
        return ctx != null && ctx.platformAdmin();
    }

    public static void clear() {
        CTX.remove();
    }
}