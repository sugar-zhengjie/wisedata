package com.dataagent.common.util;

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
        if (value instanceof String text) {
            String trimmed = text.trim();
            if (trimmed.isEmpty() || isNullPlaceholder(trimmed)) {
                return null;
            }
            if (sqlType == null || sqlType.isBlank()) {
                return trimmed;
            }
            String type = sqlType.trim().toUpperCase(Locale.ROOT);
            if (isIntegerType(type)) {
                try {
                    return Long.parseLong(trimmed);
                } catch (NumberFormatException e) {
                    return null;
                }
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
        if (value instanceof Number) {
            return value;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : coerce(text, sqlType);
    }

    private static boolean isIntegerType(String type) {
        return type.startsWith("BIGINT")
                || type.equals("INT")
                || type.equals("INTEGER")
                || type.startsWith("SMALLINT")
                || type.startsWith("TINYINT");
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
