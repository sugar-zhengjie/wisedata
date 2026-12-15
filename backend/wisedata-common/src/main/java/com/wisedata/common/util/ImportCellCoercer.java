package com.wisedata.common.util;

import java.util.Locale;

/**
 * 导入数据写入数据库前的单元格值规范化。
 */
public final class ImportCellCoercer {

    private ImportCellCoercer() {
    }

    /**
     * 按目标 SQL 类型规范化单元格值：空白转 null，数值列解析为数值类型。
     *
     * @param value   原始值
     * @param sqlType 目标列 SQL 类型，可为 null
     * @return 规范化后的 JDBC 绑定值
     */
    public static Object coerce(Object value, String sqlType) {
        if (value == null) {
            return null;
        }
        if (sqlType == null || sqlType.isBlank()) {
            return value instanceof String s ? s.trim() : value;
        }
        String type = sqlType.trim().toUpperCase(Locale.ROOT);
        if (value instanceof Boolean bool) {
            if (isIntegerType(type) || isBooleanType(type)) {
                return bool ? 1 : 0;
            }
            return bool;
        }
        if (value instanceof Number) {
            return value;
        }
        if (value instanceof String text) {
            String trimmed = text.trim();
            if (trimmed.isEmpty() || isNullPlaceholder(trimmed)) {
                return null;
            }
            if (isIntegerType(type) || isBooleanType(type)) {
                Long n = parseIntegerToken(trimmed);
                return n;
            }
            if (isDecimalType(type)) {
                try {
                    return Double.parseDouble(trimmed);
                } catch (NumberFormatException e) {
                    return null;
                }
            }
            return trimmed;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : coerce(text, sqlType);
    }

    private static Long parseIntegerToken(String trimmed) {
        try {
            return Long.parseLong(trimmed);
        } catch (NumberFormatException ignored) {
            Boolean b = parseBooleanToken(trimmed);
            return b == null ? null : (b ? 1L : 0L);
        }
    }

    private static Boolean parseBooleanToken(String trimmed) {
        return switch (trimmed.toLowerCase(Locale.ROOT)) {
            case "true", "t", "yes", "y", "1", "on" -> true;
            case "false", "f", "no", "n", "0", "off" -> false;
            default -> null;
        };
    }

    private static boolean isIntegerType(String type) {
        return type.startsWith("BIGINT")
                || type.equals("INT")
                || type.equals("INTEGER")
                || type.startsWith("MEDIUMINT")
                || type.startsWith("SMALLINT")
                || type.startsWith("TINYINT");
    }

    private static boolean isBooleanType(String type) {
        return type.startsWith("BIT")
                || type.startsWith("BOOL");
    }

    private static boolean isDecimalType(String type) {
        return type.startsWith("DOUBLE")
                || type.startsWith("FLOAT")
                || type.startsWith("DECIMAL")
                || type.startsWith("NUMERIC");
    }

    private static boolean isNullPlaceholder(String trimmed) {
        return switch (trimmed) {
            case "-", "--", "/", "N/A", "n/a", "NA", "na", "NULL", "null", "无" -> true;
            default -> false;
        };
    }
}
