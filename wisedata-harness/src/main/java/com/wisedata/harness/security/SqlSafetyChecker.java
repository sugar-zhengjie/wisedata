package com.wisedata.harness.security;

import com.wisedata.core.config.HarnessProperties;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.regex.Pattern;

@Component
public class SqlSafetyChecker {

    private static final Pattern DDL = Pattern.compile("(?i)\\b(drop|truncate|alter|create|grant|revoke)\\b");
    private static final Pattern DML_WRITE = Pattern.compile("(?i)\\b(delete|update|insert)\\b");
    private static final Pattern UNION_INJECT = Pattern.compile("(?i)union\\s+select");

    private final HarnessProperties harnessProperties;

    public SqlSafetyChecker(HarnessProperties harnessProperties) {
        this.harnessProperties = harnessProperties;
    }

    public GuardrailResult checkSqlFragment(String sql) {
        if (!harnessProperties.getSecurity().isSqlSafetyEnabled()) {
            return GuardrailResult.builder().allowed(true).build();
        }
        if (sql == null || sql.isBlank()) {
            return GuardrailResult.builder().allowed(true).build();
        }
        String s = sql.trim();
        if (DDL.matcher(s).find()) {
            return deny("SQL_DDL_BLOCKED", "不允许 DDL 语句");
        }
        if (DML_WRITE.matcher(s).find()) {
            return deny("SQL_WRITE_BLOCKED", "问数/只读上下文不允许 DML");
        }
        if (UNION_INJECT.matcher(s).find()) {
            return deny("SQL_UNION_BLOCKED", "疑似 SQL 注入模式");
        }
        if (s.contains(";") && s.indexOf(';') < s.length() - 1) {
            return deny("SQL_MULTI_STMT", "不允许多语句执行");
        }
        return GuardrailResult.builder().allowed(true).ruleId("SQL_PASS").build();
    }

    private GuardrailResult deny(String ruleId, String msg) {
        return GuardrailResult.builder()
                .allowed(false)
                .ruleId(ruleId)
                .severity("HIGH")
                .message(msg)
                .build();
    }

    public GuardrailResult checkToolArgs(String toolName, Object sqlArg) {
        if (sqlArg == null) {
            return GuardrailResult.builder().allowed(true).build();
        }
        if (toolName != null && toolName.contains("Query") || toolName.contains("sql")) {
            return checkSqlFragment(String.valueOf(sqlArg));
        }
        return GuardrailResult.builder().allowed(true).build();
    }
}