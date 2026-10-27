package com.dataagent.common.util;

import com.dataagent.common.exception.BizException;

import java.util.regex.Pattern;

public final class SqlIdentifierValidator {

    private static final Pattern IDENTIFIER_PATTERN = Pattern.compile("^[a-zA-Z_][a-zA-Z0-9_]*$");
    private static final int MAX_LENGTH = 64;

    /**
     * 工具类私有构造，禁止实例化。
     */
    private SqlIdentifierValidator() {
    }

    /**
     * 校验 SQL 标识符命名规则与长度。
     *
     * @param identifier 待校验标识符
     * @param label      字段标签，用于错误提示
     */
    public static void validate(String identifier, String label) {
        if (identifier == null || identifier.isBlank()) {
            throw new BizException(label + " is required");
        }
        if (identifier.length() > MAX_LENGTH) {
            throw new BizException("invalid " + label + ": too long");
        }
        if (!IDENTIFIER_PATTERN.matcher(identifier).matches()) {
            throw new BizException("invalid " + label + ": " + identifier
                    + ", use letters, digits and underscore only");
        }
    }

    /**
     * 校验表名是否符合标识符规则。
     *
     * @param tableName 表名
     */
    public static void validateTableName(String tableName) {
        validate(tableName, "table name");
    }

    /**
     * 校验列名是否符合标识符规则。
     *
     * @param columnName 列名
     */
    public static void validateColumnName(String columnName) {
        validate(columnName, "column name");
    }
}
