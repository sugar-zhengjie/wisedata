package com.wisedata.common.util;

/**
 * 转义 Spring AI {@code StTemplateRenderer} / StringTemplate 特殊字符，避免 JSON、字段列表中的 {@code \{} 被当成模板表达式。
 */
public final class StTemplateEscape {

    private StTemplateEscape() {
    }

    public static String escape(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length() + 16);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '{' || c == '}' || c == '\\') {
                sb.append('\\');
            }
            sb.append(c);
        }
        return sb.toString();
    }
}