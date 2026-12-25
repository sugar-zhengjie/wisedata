package com.wisedata.common.observability;

import org.slf4j.MDC;

/**
 * 请求链路 MDC 字段，便于日志关联同一 HTTP 请求与项目/用户上下文。
 */
public final class RequestMdc {

    public static final String REQUEST_ID = "requestId";
    public static final String PROJECT_CODE = "projectCode";
    public static final String PROJECT_ID = "projectId";
    public static final String USER = "user";
    public static final String SESSION_ID = "sessionId";

    private RequestMdc() {
    }

    public static void putRequestId(String requestId) {
        if (requestId != null && !requestId.isBlank()) {
            MDC.put(REQUEST_ID, requestId);
        }
    }

    public static void putProject(long projectId, String projectCode) {
        MDC.put(PROJECT_ID, String.valueOf(projectId));
        if (projectCode != null && !projectCode.isBlank()) {
            MDC.put(PROJECT_CODE, projectCode);
        }
    }

    public static void putUser(String username) {
        if (username != null && !username.isBlank()) {
            MDC.put(USER, username);
        }
    }

    public static void putSessionId(String sessionId) {
        if (sessionId != null && !sessionId.isBlank()) {
            MDC.put(SESSION_ID, sessionId);
        }
    }

    public static void clear() {
        MDC.clear();
    }
}