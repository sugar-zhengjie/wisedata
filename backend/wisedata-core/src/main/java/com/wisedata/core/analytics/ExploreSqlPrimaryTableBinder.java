package com.wisedata.core.analytics;

import org.springframework.util.StringUtils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Aligns LLM-produced explore SQL with the dataset's resolved warehouse table (storageRef / project layer naming).
 */
public final class ExploreSqlPrimaryTableBinder {

    private static final Pattern FROM_TABLE = Pattern.compile(
            "(?is)\\bFROM\\s+(?:`([^`]+)`|([\\w.]+))");

    private ExploreSqlPrimaryTableBinder() {
    }

    /**
     * If the SQL does not already reference {@code warehouseTable}, rewrites the primary {@code FROM} table to it.
     */
    public static String bindPrimaryTable(String sql, String warehouseTable) {
        if (!StringUtils.hasText(sql) || !StringUtils.hasText(warehouseTable)) {
            return sql;
        }
        if (containsTableIdentifier(sql, warehouseTable)) {
            return sql;
        }
        Matcher m = FROM_TABLE.matcher(sql);
        if (!m.find()) {
            return sql;
        }
        String current = m.group(1) != null ? m.group(1) : m.group(2);
        if (current != null && tableBase(current).equalsIgnoreCase(tableBase(warehouseTable))) {
            return sql;
        }
        int valueStart = m.start(1) != -1 ? m.start(1) : m.start(2);
        int valueEnd = m.end(1) != -1 ? m.end(1) : m.end(2);
        return sql.substring(0, valueStart) + warehouseTable + sql.substring(valueEnd);
    }

    static boolean containsTableIdentifier(String sql, String warehouseTable) {
        String base = tableBase(warehouseTable);
        if (!StringUtils.hasText(base)) {
            return false;
        }
        Pattern p = Pattern.compile("(?i)(?:`" + Pattern.quote(base) + "`|\\b" + Pattern.quote(base) + "\\b)");
        return p.matcher(sql).find();
    }

    private static String tableBase(String tableRef) {
        if (tableRef == null) {
            return "";
        }
        String t = tableRef.trim();
        int dot = t.lastIndexOf('.');
        return dot >= 0 ? t.substring(dot + 1) : t;
    }
}