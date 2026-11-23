package com.wisedata.common.context;

/**
 * 请求级项目上下文（由 HTTP Filter 设置）。
 */
public final class ProjectContextHolder {

    public static final long DEFAULT_PROJECT_ID = 1L;
    public static final String DEFAULT_PROJECT_CODE = "default";

    private static final ThreadLocal<ProjectContext> CTX = new ThreadLocal<>();

    private ProjectContextHolder() {
    }

    public static void set(ProjectContext context) {
        CTX.set(context);
    }

    public static ProjectContext get() {
        return CTX.get();
    }

    public static long requireProjectId() {
        ProjectContext ctx = CTX.get();
        if (ctx != null && ctx.projectId() != null) {
            return ctx.projectId();
        }
        return DEFAULT_PROJECT_ID;
    }

    public static String requireProjectCode() {
        ProjectContext ctx = CTX.get();
        if (ctx != null && ctx.projectCode() != null && !ctx.projectCode().isBlank()) {
            return ctx.projectCode();
        }
        return DEFAULT_PROJECT_CODE;
    }

    public static void clear() {
        CTX.remove();
    }
}