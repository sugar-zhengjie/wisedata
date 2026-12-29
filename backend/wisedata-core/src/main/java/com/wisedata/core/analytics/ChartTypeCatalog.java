package com.wisedata.core.analytics;

import java.util.Locale;
import java.util.Set;

public final class ChartTypeCatalog {

    public static final Set<String> ALLOWED = Set.of(
            "table", "bar", "bar_horizontal", "stacked_bar", "line", "area", "pie", "rose",
            "funnel", "radar", "dual_axis", "kpi");

    private ChartTypeCatalog() {
    }

    public static String normalize(String raw, boolean exploreMultiMeasure) {
        if (exploreMultiMeasure) {
            return "table";
        }
        if (raw == null || raw.isBlank()) {
            return "bar";
        }
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        if ("column".equals(lower)) {
            return "bar";
        }
        if (ALLOWED.contains(lower)) {
            return lower;
        }
        if (lower.contains("table") || lower.contains("表格")) {
            return "table";
        }
        if (lower.contains("line") || lower.contains("折线")) {
            return "line";
        }
        return "bar";
    }
}