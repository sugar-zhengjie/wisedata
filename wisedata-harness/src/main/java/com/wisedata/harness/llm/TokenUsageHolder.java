package com.wisedata.harness.llm;

import lombok.Data;

public final class TokenUsageHolder {

    private static final ThreadLocal<UsageSnapshot> CURRENT = new ThreadLocal<>();

    private TokenUsageHolder() {
    }

    public static void reset() {
        CURRENT.remove();
    }

    public static void add(int prompt, int completion, String source) {
        UsageSnapshot snap = CURRENT.get();
        if (snap == null) {
            snap = new UsageSnapshot();
            CURRENT.set(snap);
        }
        snap.promptTokens += prompt;
        snap.completionTokens += completion;
        snap.source = source;
    }

    public static UsageSnapshot get() {
        return CURRENT.get();
    }

    @Data
    public static class UsageSnapshot {
        private int promptTokens;
        private int completionTokens;
        private String source = "ESTIMATE";

        public int getTotalTokens() {
            return promptTokens + completionTokens;
        }
    }
}