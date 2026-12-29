package com.wisedata.common.util;

import java.net.URI;

/**
 * OpenAI 兼容 Chat/Embedding 客户端的 baseUrl 规范化（Spring AI 会在根地址上追加 /chat/completions 等）。
 */
public final class OpenAiCompatibleBaseUrl {

    private OpenAiCompatibleBaseUrl() {
    }

    /**
     * @param baseUrl 用户填写的根地址，可为空
     * @return 去掉错误后缀与尾部斜杠后的根地址；对仅含域名的网关自动补 {@code /v1}（Spring AI 2.x 要求）
     */
    public static String normalize(String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) {
            return baseUrl;
        }
        String u = baseUrl.trim();
        while (u.endsWith("/")) {
            u = u.substring(0, u.length() - 1);
        }
        String lower = u.toLowerCase();
        for (String suffix : new String[] {
                "/chat/completions",
                "/v1/chat/completions",
                "/embeddings",
                "/v1/embeddings",
                "/completions"
        }) {
            if (lower.endsWith(suffix)) {
                u = u.substring(0, u.length() - suffix.length());
                while (u.endsWith("/")) {
                    u = u.substring(0, u.length() - 1);
                }
                lower = u.toLowerCase();
            }
        }
        if (shouldAppendV1(u)) {
            u = u + "/v1";
        }
        return u;
    }

    /**
     * 旧版 Alibaba/Spring AI 客户端常隐式带 /v1；2.x OpenAI 模块不会为「仅域名」的 baseUrl 补全，易打到站点根路径拿到 HTML。
     */
    private static boolean shouldAppendV1(String normalized) {
        if (!likelyMissingV1Suffix(normalized)) {
            return false;
        }
        try {
            URI uri = URI.create(normalized);
            String path = uri.getPath();
            return path == null || path.isBlank() || "/".equals(path);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** 常见兼容网关应以 /v1 或 compatible-mode/v1 结尾；仅作诊断提示用。 */
    public static boolean likelyMissingV1Suffix(String normalizedBaseUrl) {
        if (normalizedBaseUrl == null || normalizedBaseUrl.isBlank()) {
            return false;
        }
        String lower = normalizedBaseUrl.toLowerCase();
        if (lower.endsWith("/v1") || lower.contains("/compatible-mode/v1")) {
            return false;
        }
        return !lower.contains("/v1/");
    }
}