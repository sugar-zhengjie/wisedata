package com.wisedata.core.analytics;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从问数提示里识别报表要求。没写清图形、维度或指标时，交给结果自动匹配。
 */
public record BiReportIntent(String chartType, String dimension, String measure, boolean specified) {

    private static final Pattern BY_DIM = Pattern.compile("按([^，,。;；\\s]{1,16}?)(?:统计|汇总|分组|展示|看|画)");
    private static final Pattern MEASURE = Pattern.compile("(?:指标|度量|纵轴)[:：是为]?([^，,。;；\\s]{1,16})");

    public static BiReportIntent parse(String question) {
        if (question == null || question.isBlank()) {
            return auto();
        }
        String q = question.trim();
        String type = null;
        if (q.contains("饼图") || q.contains("占比图")) {
            type = "pie";
        } else if (q.contains("折线")) {
            type = "line";
        } else if (q.contains("柱状") || q.contains("柱形") || q.contains("条形")) {
            type = "bar";
        }
        String dimension = null;
        Matcher byDim = BY_DIM.matcher(q);
        if (byDim.find()) {
            dimension = byDim.group(1);
        }
        String measure = null;
        Matcher measureMatcher = MEASURE.matcher(q);
        if (measureMatcher.find()) {
            measure = measureMatcher.group(1);
        }
        boolean specified = type != null || dimension != null || measure != null;
        return new BiReportIntent(type, dimension, measure, specified);
    }

    public static BiReportIntent auto() {
        return new BiReportIntent(null, null, null, false);
    }

    public String describe() {
        if (!specified) {
            return "按当前结果自动匹配";
        }
        String shape = switch (chartType == null ? "" : chartType) {
            case "pie" -> "饼图";
            case "line" -> "折线图";
            case "bar" -> "柱状图";
            default -> "图形自动";
        };
        StringBuilder sb = new StringBuilder(shape);
        if (dimension != null) {
            sb.append("，维度「").append(dimension).append("」");
        }
        if (measure != null) {
            sb.append("，指标「").append(measure).append("」");
        }
        return sb.toString();
    }
}
