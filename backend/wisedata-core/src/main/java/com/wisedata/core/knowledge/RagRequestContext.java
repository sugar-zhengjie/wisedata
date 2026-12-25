package com.wisedata.core.knowledge;

/**
 * 请求级 RAG 行为（如同步 HTTP 草案生成时跳过昂贵 LLM Rerank）。
 */
public final class RagRequestContext {

    private static final ThreadLocal<Boolean> SKIP_LLM_RERANK = new ThreadLocal<>();

    private RagRequestContext() {
    }

    public static void setSkipLlmRerank(boolean skip) {
        if (skip) {
            SKIP_LLM_RERANK.set(Boolean.TRUE);
        } else {
            SKIP_LLM_RERANK.remove();
        }
    }

    public static boolean skipLlmRerank() {
        return Boolean.TRUE.equals(SKIP_LLM_RERANK.get());
    }

    public static void clear() {
        SKIP_LLM_RERANK.remove();
    }
}