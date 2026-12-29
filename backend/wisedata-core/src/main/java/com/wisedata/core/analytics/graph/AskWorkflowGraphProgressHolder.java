package com.wisedata.core.analytics.graph;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Thread-local hook so SSE layer can receive node progress while Harness still calls {@code AnalyticsAgentFacade}.
 */
public final class AskWorkflowGraphProgressHolder {

    private static final ThreadLocal<Consumer<AskGraphStreamEvent>> PROGRESS = new ThreadLocal<>();

    private AskWorkflowGraphProgressHolder() {
    }

    public static Consumer<AskGraphStreamEvent> current() {
        return PROGRESS.get();
    }

    public static void run(Consumer<AskGraphStreamEvent> progress, Runnable action) {
        run(progress, () -> {
            action.run();
            return null;
        });
    }

    public static <T> T run(Consumer<AskGraphStreamEvent> progress, Supplier<T> action) {
        if (progress == null) {
            return action.get();
        }
        PROGRESS.set(progress);
        try {
            return action.get();
        } finally {
            PROGRESS.remove();
        }
    }
}