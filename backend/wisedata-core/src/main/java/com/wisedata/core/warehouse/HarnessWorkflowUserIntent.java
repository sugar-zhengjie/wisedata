package com.wisedata.core.warehouse;

import java.util.Locale;

/**
 * 慧数（Harness）会话内用户对建仓/指标澄清的显式用语（避免未确认就自动生成 ETL）。
 */
public final class HarnessWorkflowUserIntent {

    private HarnessWorkflowUserIntent() {
    }

    public static boolean userExplicitlyBuildWarehouse(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        String lower = message.toLowerCase(Locale.ROOT);
        String raw = message.trim();
        if (freshAnalyticsQuestionHeuristic(raw)) {
            return matchesExplicitBuildCommand(lower, raw);
        }
        return containsAny(lower, raw,
                "确认建仓", "开始建仓", "先生成etl", "先生成 etl", "生成清洗", "生成etl", "先清洗", "先建仓",
                "先分层", "先跑etl", "需要建仓", "帮我建仓", "请建仓");
    }

    public static boolean userConfirmedBuild(String message) {
        return userExplicitlyBuildWarehouse(message);
    }

    /**
     * 新的一轮问数（非对当前澄清/确认的短句续答）。
     */
    public static boolean looksLikeFreshAnalyticsQuestion(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        String raw = message.trim();
        if (matchesExplicitBuildCommand(raw.toLowerCase(Locale.ROOT), raw) || userClaimsPublishedMetrics(raw)) {
            return false;
        }
        return freshAnalyticsQuestionHeuristic(raw);
    }

    private static boolean freshAnalyticsQuestionHeuristic(String raw) {
        if (raw.length() >= 36) {
            return true;
        }
        if (raw.contains("？") || raw.contains("?")) {
            return raw.length() >= 12;
        }
        String lower = raw.toLowerCase(Locale.ROOT);
        String[] cues = {"比较", "按", "占比", "趋势", "统计", "发生率", "汇总", "分层", "治疗臂", "对照组",
                "有多少", "多少", "受试者", "剂量", "中断", "ae", "不良事件", "例数", "人数",
                "group by", "同比", "环比"};
        int hits = 0;
        for (String c : cues) {
            if (lower.contains(c.toLowerCase(Locale.ROOT)) || raw.contains(c)) {
                hits++;
            }
        }
        return hits >= 2 || (hits >= 1 && raw.length() >= 18);
    }

    /** 长问句内仅认明确建仓指令，避免「分层展示」等分析用语误判为建仓。 */
    private static boolean matchesExplicitBuildCommand(String lower, String raw) {
        return containsAny(lower, raw,
                "确认建仓", "开始建仓", "请建仓", "帮我建仓", "需要建仓", "先建仓", "先清洗",
                "先生成etl", "先生成 etl", "生成清洗", "生成etl", "先跑etl");
    }

    public static boolean userClaimsPublishedMetrics(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        String lower = message.toLowerCase(Locale.ROOT);
        String raw = message.trim();
        return containsAny(lower, raw,
                "已有指标", "已发布指标", "有指标", "用指标", "指标已发布", "走已有指标", "不建仓");
    }

    private static boolean containsAny(String lower, String raw, String... tokens) {
        for (String t : tokens) {
            if (t.length() <= 3) {
                if (lower.contains(t.toLowerCase(Locale.ROOT))) {
                    return true;
                }
            } else if (lower.contains(t.toLowerCase(Locale.ROOT)) || raw.contains(t)) {
                return true;
            }
        }
        return false;
    }
}