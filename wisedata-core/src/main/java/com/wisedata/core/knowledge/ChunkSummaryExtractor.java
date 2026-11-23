package com.wisedata.core.knowledge;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class ChunkSummaryExtractor {

    private static final int DEFAULT_MAX = 280;

    public String summarize(String vectorType, String content) {
        if (!StringUtils.hasText(content)) {
            return "";
        }
        String trimmed = content.trim().replaceAll("\\s+", " ");
        if (trimmed.length() <= DEFAULT_MAX) {
            return trimmed;
        }
        return trimmed.substring(0, DEFAULT_MAX - 1) + "…";
    }

    public String summarizeSchema(String tableLabel, String columnLabel, String type, String comment) {
        StringBuilder sb = new StringBuilder("Schema ");
        sb.append(tableLabel);
        if (StringUtils.hasText(columnLabel)) {
            sb.append(" · 列 ").append(columnLabel);
        }
        if (StringUtils.hasText(type)) {
            sb.append(" · 类型 ").append(type);
        }
        if (StringUtils.hasText(comment)) {
            sb.append(" · ").append(comment);
        }
        return summarize("TABLE_SCHEMA", sb.toString());
    }
}