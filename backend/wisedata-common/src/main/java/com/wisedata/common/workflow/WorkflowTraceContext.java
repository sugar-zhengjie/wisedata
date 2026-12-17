package com.wisedata.common.workflow;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 当前请求线程上的问数 Workflow 追踪上下文（由 Harness 调度入口设置）。
 */
public final class WorkflowTraceContext {

    private static final ThreadLocal<String> SESSION = new ThreadLocal<>();
    private static final ThreadLocal<Deque<String>> SPAN_STACK = ThreadLocal.withInitial(ArrayDeque::new);
    private static final ThreadLocal<Map<String, Object>> ATTRIBUTES = ThreadLocal.withInitial(HashMap::new);

    private WorkflowTraceContext() {
    }

    public static void setSession(String sessionId) {
        SESSION.set(sessionId);
    }

    public static Optional<String> session() {
        return Optional.ofNullable(SESSION.get());
    }

    public static void pushSpan(String spanId) {
        SPAN_STACK.get().push(spanId);
    }

    public static void popSpan() {
        Deque<String> stack = SPAN_STACK.get();
        if (!stack.isEmpty()) {
            stack.pop();
        }
    }

    public static String currentParentId() {
        Deque<String> stack = SPAN_STACK.get();
        return stack.isEmpty() ? null : stack.peek();
    }

    public static void setAttribute(String key, Object value) {
        if (key == null) {
            return;
        }
        ATTRIBUTES.get().put(key, value);
    }

    public static Object getAttribute(String key) {
        return ATTRIBUTES.get().get(key);
    }

    public static void clear() {
        SESSION.remove();
        SPAN_STACK.get().clear();
        SPAN_STACK.remove();
        ATTRIBUTES.get().clear();
        ATTRIBUTES.remove();
    }
}