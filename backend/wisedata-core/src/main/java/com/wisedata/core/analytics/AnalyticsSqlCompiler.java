package com.wisedata.core.analytics;

import com.wisedata.common.exception.BizException;
import com.wisedata.common.util.SqlIdentifierValidator;
import com.wisedata.core.analytics.dto.AdHocMeasure;
import com.wisedata.core.analytics.dto.AnalyticsFilter;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.datasource.JdbcDataSourceConnector;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public final class AnalyticsSqlCompiler {

    private static final Pattern UNSAFE_FORMULA = Pattern.compile(
            "(?i)(;|--|/\\*|\\b(drop|delete|insert|update|alter|union|sleep)\\b)");
    private static final Pattern NUMBER = Pattern.compile("-?\\d+(\\.\\d+)?");

    private AnalyticsSqlCompiler() {
    }

    public record CompiledSql(String sql, String compareSql) {
    }

    public static CompiledSql compileExplore(String dialect, String quotedTable, AnalyticsQuery query) {
        return new CompiledSql(selectExplore(dialect, quotedTable, query), null);
    }

    /** 多表探索问数：仅允许只读 SELECT，拒绝 DML/注入片段。 */
    public static String assertExploreOverrideSql(String sql) {
        if (sql == null || sql.isBlank()) {
            throw new BizException("探索 SQL 为空");
        }
        String trimmed = sql.trim();
        if (!trimmed.regionMatches(true, 0, "SELECT", 0, 6)) {
            throw new BizException("探索 SQL 必须为 SELECT");
        }
        if (UNSAFE_FORMULA.matcher(trimmed).find()) {
            throw new BizException("探索 SQL 不允许");
        }
        return trimmed;
    }

    static String selectExplore(String dialect, String quotedTable, AnalyticsQuery query) {
        List<String> dims = query.getDimensions() == null ? List.of() : query.getDimensions();
        List<String> select = new ArrayList<>();
        List<String> group = new ArrayList<>();
        for (String dim : dims) {
            String quoted = quote(dialect, dim);
            String expr = quoted;
            if (query.getDimensionGroupExprs() != null && query.getDimensionGroupExprs().containsKey(dim)) {
                expr = query.getDimensionGroupExprs().get(dim);
            }
            select.add(expr + " AS " + quoted);
            group.add(expr);
        }
        if (query.getAdHocMeasures() != null) {
            for (AdHocMeasure measure : query.getAdHocMeasures()) {
                if (measure.getSqlExpr() == null || measure.getSqlExpr().isBlank()
                        || UNSAFE_FORMULA.matcher(measure.getSqlExpr()).find()) {
                    throw new BizException("探索度量表达式不允许");
                }
                String alias = quote(dialect, measure.getAlias());
                select.add(measure.getSqlExpr() + " AS " + alias);
            }
        }
        StringBuilder sql = new StringBuilder("SELECT ");
        sql.append(String.join(", ", select));
        sql.append(" FROM ").append(quotedTable);
        List<String> where = whereClauses(dialect, query);
        if (!where.isEmpty()) {
            sql.append(" WHERE ").append(String.join(" AND ", where));
        }
        if (!group.isEmpty()) {
            sql.append(" GROUP BY ").append(String.join(", ", group));
        }
        if (!group.isEmpty()) {
            sql.append(" ORDER BY ").append(String.join(", ", group));
        }
        return sql.toString();
    }

    public static CompiledSql compile(String dialect, String quotedTable, String formula, String metricCode,
                                      AnalyticsQuery query) {
        String current = select(dialect, quotedTable, formula, metricCode, query);
        String compare = null;
        if (isComparison(query.getComparison())) {
            AnalyticsQuery previous = AnalyticsCompare.previousPeriod(query);
            compare = select(dialect, quotedTable, formula, metricCode, previous);
        }
        return new CompiledSql(current, compare);
    }

    public static String pivotSql(String dialect, String quotedTable, String dimension, String measure) {
        String dim = quote(dialect, dimension);
        String agg;
        String alias;
        if (measure == null || measure.isBlank()) {
            agg = "COUNT(*)";
            alias = quote(dialect, "value");
        } else {
            String quotedMeasure = quote(dialect, measure);
            agg = "SUM(" + quotedMeasure + ")";
            alias = quotedMeasure;
        }
        return "SELECT " + dim + ", " + agg + " AS " + alias
                + " FROM " + quotedTable
                + " GROUP BY " + dim
                + " ORDER BY " + alias + " DESC";
    }

    static String select(String dialect, String quotedTable, String formula, String metricCode, AnalyticsQuery query) {
        if (formula == null || formula.isBlank() || UNSAFE_FORMULA.matcher(formula).find()) {
            throw new BizException("metric formula is not allowed");
        }
        String metricAlias = quote(dialect, metricCode);
        List<String> dims = query.getDimensions() == null ? List.of() : query.getDimensions();
        List<String> select = new ArrayList<>();
        List<String> group = new ArrayList<>();
        String timeExpr = null;
        for (String dim : dims) {
            String quoted = quote(dialect, dim);
            String expr = quoted;
            if (dim.equals(query.getTimeColumn()) && query.getTimeGrain() != null && !query.getTimeGrain().isBlank()) {
                expr = grainExpr(dialect, quoted, query.getTimeGrain());
                timeExpr = expr;
            }
            select.add(expr + " AS " + quoted);
            group.add(expr);
        }
        select.add(formula + " AS " + metricAlias);
        StringBuilder sql = new StringBuilder("SELECT ");
        sql.append(String.join(", ", select));
        sql.append(" FROM ").append(quotedTable);
        List<String> where = whereClauses(dialect, query);
        if (!where.isEmpty()) {
            sql.append(" WHERE ").append(String.join(" AND ", where));
        }
        if (!group.isEmpty()) {
            sql.append(" GROUP BY ").append(String.join(", ", group));
        }
        if (timeExpr != null) {
            sql.append(" ORDER BY ").append(timeExpr).append(" ASC");
        } else if (!group.isEmpty()) {
            sql.append(" ORDER BY ").append(metricAlias).append(" DESC");
        }
        return sql.toString();
    }

    public static List<String> whereClauses(String dialect, AnalyticsQuery query) {
        List<String> where = new ArrayList<>();
        if (query.getTimeColumn() != null && query.getTimeStart() != null && query.getTimeEnd() != null) {
            String col = quote(dialect, query.getTimeColumn());
            LocalDate end = LocalDate.parse(query.getTimeEnd());
            where.add(col + " >= " + literal(query.getTimeStart()));
            where.add(col + " < " + literal(end.plusDays(1).toString()));
        }
        if (query.getFilters() != null) {
            for (AnalyticsFilter filter : query.getFilters()) {
                where.add(predicate(dialect, filter));
            }
        }
        return where;
    }

    public static String predicate(String dialect, AnalyticsFilter filter) {
        String col = quote(dialect, filter.getColumn());
        String op = filter.getOp() == null ? "eq" : filter.getOp().trim().toLowerCase(Locale.ROOT);
        String value = filter.getValue() == null ? "" : filter.getValue().trim();
        return switch (op) {
            case "eq" -> col + " = " + literal(value);
            case "ne" -> col + " <> " + literal(value);
            case "gt" -> col + " > " + literal(value);
            case "gte" -> col + " >= " + literal(value);
            case "lt" -> col + " < " + literal(value);
            case "lte" -> col + " <= " + literal(value);
            case "like" -> col + " LIKE " + literal("%" + value + "%");
            case "in" -> col + " IN (" + inList(value) + ")";
            case "isnotnull", "not_null", "is_not_null" -> col + " IS NOT NULL";
            default -> throw new BizException("unsupported filter op: " + op);
        };
    }

    public static String quote(String dialect, String identifier) {
        SqlIdentifierValidator.validate(identifier, "identifier");
        return JdbcDataSourceConnector.quoteStatic(identifier, dialect);
    }

    /** 将列转为整数比较用（MySQL 无 INTEGER 类型名，使用 SIGNED）。{@code quotedColumn} 为已拼好的列引用，如 ae.`ae_grade`。 */
    public static String castAsInteger(String dialect, String quotedColumn) {
        if ("PGSQL".equalsIgnoreCase(dialect)) {
            return "CAST(" + quotedColumn + " AS INTEGER)";
        }
        return "CAST(" + quotedColumn + " AS SIGNED)";
    }

    public static String grainExpr(String dialect, String quotedColumn, String grain) {
        boolean pg = "PGSQL".equalsIgnoreCase(dialect);
        return switch (grain == null ? "day" : grain) {
            case "week" -> pg
                    ? "to_char(" + quotedColumn + ", 'IYYY-IW')"
                    : "DATE_FORMAT(" + quotedColumn + ", '%x-%v')";
            case "month" -> pg
                    ? "to_char(" + quotedColumn + ", 'YYYY-MM')"
                    : "DATE_FORMAT(" + quotedColumn + ", '%Y-%m')";
            default -> pg
                    ? "CAST(" + quotedColumn + " AS date)"
                    : "DATE(" + quotedColumn + ")";
        };
    }

    static String literal(String value) {
        if (value == null) {
            throw new BizException("filter value is required");
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty() || trimmed.length() > 200 || trimmed.indexOf(';') >= 0) {
            throw new BizException("invalid filter value");
        }
        if (NUMBER.matcher(trimmed).matches()) {
            return trimmed;
        }
        return "'" + trimmed.replace("'", "''") + "'";
    }

    private static String inList(String value) {
        String[] parts = value.split(",");
        List<String> literals = new ArrayList<>();
        for (String part : parts) {
            if (!part.isBlank()) {
                literals.add(literal(part));
            }
        }
        if (literals.isEmpty()) {
            throw new BizException("invalid filter value");
        }
        return String.join(", ", literals);
    }

    private static boolean isComparison(String comparison) {
        return "mom".equals(comparison) || "yoy".equals(comparison) || "contribution".equals(comparison);
    }
}
