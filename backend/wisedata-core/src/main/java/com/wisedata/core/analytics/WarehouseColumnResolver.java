package com.wisedata.core.analytics;

import java.util.Set;

/** 数仓列名解析（大小写不敏感，保留物理列名用于 SQL）。 */
public final class WarehouseColumnResolver {

    private WarehouseColumnResolver() {
    }

    public static String resolve(Set<String> columnNames, String hint) {
        if (hint == null || hint.isBlank() || columnNames == null) {
            return null;
        }
        if (columnNames.contains(hint)) {
            return hint;
        }
        for (String n : columnNames) {
            if (n != null && n.equalsIgnoreCase(hint)) {
                return n;
            }
        }
        return null;
    }

    public static boolean contains(Set<String> columnNames, String... hints) {
        for (String h : hints) {
            if (resolve(columnNames, h) != null) {
                return true;
            }
        }
        return false;
    }
}