package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AnalyticsFilter;
import com.wisedata.core.analytics.dto.AnalyticsPlanHints;
import com.wisedata.core.analytics.dto.AnalyticsProvenance;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.SlotFillResult;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class AnalyticsSlotFiller {

    public record MetricHint(Long id, String code, String name) {
    }

    public record ColumnHint(String name, String alias) {
    }

    public record VerifiedHint(String question, AnalyticsQuery query) {
    }

    private static final Pattern FOLLOW = Pattern.compile("改成|换成|只看|只要|筛选|加上|去掉|取消|环比|同比|贡献|下钻|不要");
    private static final Pattern VERIFIED = Pattern.compile("答案正确|结果正确|这个对|确认正确");
    private static final Pattern ONLY = Pattern.compile("(?:只看|只要|筛选|下钻到)([^，,。;；\\s]{1,32})");
    private static final Pattern BY = Pattern.compile("按([^，,。;；\\s按]{1,16})");

    private AnalyticsSlotFiller() {
    }

    public static SlotFillResult fill(String question, AnalyticsQuery previous, List<MetricHint> metrics,
                                      List<ColumnHint> columns, List<VerifiedHint> verified, boolean columnsKnown) {
        return fill(question, previous, metrics, columns, verified, columnsKnown, LocalDate.now(), null);
    }

    public static SlotFillResult fill(String question, AnalyticsQuery previous, List<MetricHint> metrics,
                                      List<ColumnHint> columns, List<VerifiedHint> verified, boolean columnsKnown,
                                      LocalDate today) {
        return fill(question, previous, metrics, columns, verified, columnsKnown, today, null);
    }

    public static SlotFillResult fill(String question, AnalyticsQuery previous, List<MetricHint> metrics,
                                      List<ColumnHint> columns, List<VerifiedHint> verified, boolean columnsKnown,
                                      LocalDate today, AnalyticsPlanHints hints) {
        String text = question == null ? "" : question.trim();
        if (VERIFIED.matcher(text).find()) {
            if (previous == null || previous.getMetricCode() == null) {
                return SlotFillResult.clarify("没有可确认的上一次查询", List.of());
            }
            SlotFillResult marked = new SlotFillResult();
            marked.setMarkVerified(true);
            marked.setQuery(previous.copy());
            marked.setMessage("已记录为正确问法");
            return marked;
        }
        VerifiedHint exact = exactVerified(text, verified);
        if (exact != null && exact.query() != null) {
            AnalyticsQuery locked = exact.query().copy();
            locked.setQuestion(text);
            SlotFillResult result = SlotFillResult.ready(locked);
            result.setLocked(true);
            result.setVerifiedMatch("exact");
            copyHints(result, hints);
            return result;
        }
        AnalyticsQuery basePrevious = previous;
        VerifiedHint prefix = prefixVerified(text, verified);
        if (prefix != null && prefix.query() != null) {
            basePrevious = prefix.query();
        }
        boolean followUp = looksLikeFollowUp(text, basePrevious, metrics) || prefix != null;
        AnalyticsQuery query = followUp && basePrevious != null ? basePrevious.copy() : new AnalyticsQuery();
        query.setQuestion(text);
        if (!followUp) {
            query.setDimensions(new ArrayList<>());
            query.setFilters(new ArrayList<>());
            query.setComparison("none");
            query.setChartType(null);
            query.setTimeColumn(null);
            query.setTimeGrain(null);
            query.setTimeStart(null);
            query.setTimeEnd(null);
            query.setSeriesField(null);
        }
        if (query.getFilters() == null) {
            query.setFilters(new ArrayList<>());
        }
        if (query.getDimensions() == null) {
            query.setDimensions(new ArrayList<>());
        }
        if (query.getComparison() == null) {
            query.setComparison("none");
        }

        List<MetricHint> hits = new ArrayList<>(matchMetrics(text, metrics));
        if (hints != null && hints.getTermHits() != null) {
            for (AnalyticsProvenance.TermHit th : hints.getTermHits()) {
                if (th.getTargetType() != null && "METRIC".equalsIgnoreCase(th.getTargetType())
                        && th.getMetricCode() != null) {
                    for (MetricHint m : metrics) {
                        if (th.getMetricCode().equalsIgnoreCase(m.code())
                                && hits.stream().noneMatch(h -> h.code().equalsIgnoreCase(m.code()))) {
                            hits.add(m);
                        }
                    }
                }
            }
        }
        if (hints != null && hints.getSchemaColumnCandidates() != null) {
            for (String c : hints.getSchemaColumnCandidates()) {
                if (columns.stream().noneMatch(col -> col.name().equals(c))) {
                    columns = new ArrayList<>(columns);
                    columns.add(new ColumnHint(c, c));
                }
            }
        }
        if (hits.size() > 1) {
            List<String> names = hits.stream().map(MetricHint::name).toList();
            return SlotFillResult.clarify("匹配到多个指标，请说明要看哪一个：" + String.join("、", names), names);
        }
        if (hits.size() == 1) {
            MetricHint hit = hits.getFirst();
            query.setMetricId(hit.id());
            query.setMetricCode(hit.code());
            query.setMetricName(hit.name());
        } else if (!followUp || query.getMetricCode() == null) {
            return SlotFillResult.clarify("未匹配到已发布指标", List.of());
        }

        String chart = chartType(text);
        if (chart != null) {
            query.setChartType(chart);
        }
        if (text.contains("取消环比") || text.contains("不要环比") || text.contains("取消同比") || text.contains("不要同比")) {
            query.setComparison("none");
        } else if (text.contains("贡献") || text.contains("为什么下降") || text.contains("为什么上升") || text.contains("为什么降") || text.contains("为什么涨")) {
            query.setComparison("contribution");
        } else if (text.contains("同比")) {
            query.setComparison("yoy");
        } else if (text.contains("环比")) {
            query.setComparison("mom");
        }

        String grain = grain(text);
        if (grain != null) {
            query.setTimeGrain(grain);
        } else if (text.contains("趋势") && query.getTimeGrain() == null) {
            query.setTimeGrain("day");
        }
        applyTimeRange(text, query, today);

        List<String> mentioned = matchColumns(text, columns);
        if (followUp && !mentioned.isEmpty() && (text.contains("换成") || text.contains("按"))) {
            query.setDimensions(new ArrayList<>(mentioned));
        } else if (followUp && text.contains("加上") && !mentioned.isEmpty()) {
            LinkedHashSet<String> dims = new LinkedHashSet<>(query.getDimensions());
            dims.addAll(mentioned);
            query.setDimensions(new ArrayList<>(dims));
        } else if (!followUp) {
            query.setDimensions(new ArrayList<>(mentioned));
        }

        if (text.contains("取消筛选") || text.contains("去掉筛选") || text.contains("清除筛选")) {
            query.setFilters(new ArrayList<>());
        }
        Matcher only = ONLY.matcher(text);
        if (only.find()) {
            String value = only.group(1);
            String column = filterColumn(text, value, query, columns);
            if (column == null) {
                if (columnsKnown) {
                    return SlotFillResult.clarify("请说明要筛选的字段", List.of());
                }
            } else {
                query.getFilters().removeIf(filter -> column.equals(filter.getColumn()));
                AnalyticsFilter filter = new AnalyticsFilter();
                filter.setColumn(column);
                filter.setOp("eq");
                filter.setValue(value);
                query.getFilters().add(filter);
            }
        }

        String timeColumn = mentionedTime(text, columns);
        if (timeColumn == null && followUp) {
            timeColumn = query.getTimeColumn();
        }
        if (timeColumn == null && (query.getTimeGrain() != null || isComparison(query.getComparison()))) {
            timeColumn = firstDateColumn(columns);
        }
        if (timeColumn != null) {
            query.setTimeColumn(timeColumn);
        }
        if (query.getTimeGrain() != null && query.getTimeColumn() != null
                && !query.getDimensions().contains(query.getTimeColumn())) {
            List<String> dims = new ArrayList<>();
            dims.add(query.getTimeColumn());
            dims.addAll(query.getDimensions());
            query.setDimensions(dims);
        }
        if (columnsKnown && isComparison(query.getComparison())) {
            if (query.getTimeColumn() == null) {
                return SlotFillResult.clarify("数据集没有可用的时间列，无法做对比", List.of());
            }
            if (query.getTimeStart() == null || query.getTimeEnd() == null) {
                return SlotFillResult.clarify("做对比需要时间范围，例如本月、上月或近30天", List.of());
            }
            boolean businessDim = query.getDimensions().stream().anyMatch(dim -> !dim.equals(query.getTimeColumn()));
            if ("contribution".equals(query.getComparison()) && !businessDim) {
                return SlotFillResult.clarify("贡献度需要按某个业务维度拆开", List.of());
            }
        }
        if (query.getChartType() == null) {
            if (query.getDimensions().isEmpty() || onlyTimeDimension(query)) {
                query.setChartType(query.getTimeGrain() != null ? "line" : "kpi");
            } else if (query.getTimeGrain() != null) {
                query.setChartType("line");
            } else if (text.contains("占比")) {
                query.setChartType("pie");
            } else {
                query.setChartType("bar");
            }
        }
        if ("stacked_bar".equals(query.getChartType()) && query.getDimensions().size() >= 2) {
            query.setSeriesField(query.getDimensions().get(1));
        }
        if (query.getLimit() == null) {
            query.setLimit(200);
        }
        SlotFillResult ready = SlotFillResult.ready(query);
        if (prefix != null) {
            ready.setVerifiedMatch("prefix");
        }
        copyHints(ready, hints);
        return ready;
    }

    private static void copyHints(SlotFillResult result, AnalyticsPlanHints hints) {
        if (hints == null) {
            return;
        }
        if (hints.getTermHits() != null) {
            result.setTermHits(new ArrayList<>(hints.getTermHits()));
        }
        if (hints.getSchemaColumnCandidates() != null) {
            result.setSchemaCandidatesUsed(new ArrayList<>(hints.getSchemaColumnCandidates()));
        }
        if (hints.getVerifiedMatch() != null) {
            result.setVerifiedMatch(hints.getVerifiedMatch());
        }
    }

    private static boolean onlyTimeDimension(AnalyticsQuery query) {
        return query.getDimensions().size() == 1 && query.getDimensions().getFirst().equals(query.getTimeColumn());
    }

    private static boolean looksLikeFollowUp(String question, AnalyticsQuery previous, List<MetricHint> metrics) {
        if (previous == null || previous.getMetricCode() == null) {
            return false;
        }
        if (FOLLOW.matcher(question).find()) {
            return true;
        }
        boolean mentionsMetric = metrics.stream().anyMatch(metric -> contains(question, metric.name()) || contains(question, metric.code()));
        return !mentionsMetric && question.length() <= 24;
    }

    private static VerifiedHint exactVerified(String question, List<VerifiedHint> verified) {
        if (verified == null) {
            return null;
        }
        String normalized = normalize(question);
        for (VerifiedHint hint : verified) {
            if (hint != null && hint.question() != null && normalize(hint.question()).equals(normalized)) {
                return hint;
            }
        }
        return null;
    }

    private static VerifiedHint prefixVerified(String question, List<VerifiedHint> verified) {
        if (verified == null) {
            return null;
        }
        String normalized = normalize(question);
        VerifiedHint best = null;
        int bestLen = 0;
        for (VerifiedHint hint : verified) {
            if (hint == null || hint.question() == null) {
                continue;
            }
            String candidate = normalize(hint.question());
            if (candidate.length() >= 4 && normalized.startsWith(candidate) && candidate.length() < normalized.length()
                    && candidate.length() > bestLen) {
                best = hint;
                bestLen = candidate.length();
            }
        }
        return best;
    }

    private static List<MetricHint> matchMetrics(String question, List<MetricHint> metrics) {
        List<MetricHint> hits = new ArrayList<>();
        if (metrics == null) {
            return hits;
        }
        for (MetricHint metric : metrics) {
            if (metric == null) {
                continue;
            }
            if (contains(question, metric.name()) || contains(question, metric.code())) {
                hits.add(metric);
            }
        }
        hits.removeIf(hit -> hits.stream().anyMatch(other -> other != hit
                && other.name() != null && hit.name() != null
                && other.name().contains(hit.name())
                && contains(question, other.name())));
        return hits;
    }

    private static List<String> matchColumns(String question, List<ColumnHint> columns) {
        LinkedHashSet<String> names = new LinkedHashSet<>();
        if (columns == null) {
            return List.of();
        }
        Matcher by = BY.matcher(question);
        while (by.find()) {
            String token = by.group(1);
            String column = resolveColumn(token, columns);
            if (column != null) {
                names.add(column);
            }
        }
        for (ColumnHint column : columns) {
            if (contains(question, column.name()) || contains(question, column.alias())) {
                names.add(column.name());
            }
        }
        return new ArrayList<>(names);
    }

    private static String resolveColumn(String token, List<ColumnHint> columns) {
        if (token == null) {
            return null;
        }
        for (ColumnHint column : columns) {
            if (token.equals(column.name()) || token.equals(column.alias())
                    || (column.alias() != null && token.contains(column.alias()))
                    || (column.name() != null && token.contains(column.name()))) {
                return column.name();
            }
        }
        return null;
    }

    private static String filterColumn(String question, String value, AnalyticsQuery query, List<ColumnHint> columns) {
        if (columns != null) {
            for (ColumnHint column : columns) {
                if (contains(question, column.name()) && !value.equals(column.name())) {
                    return column.name();
                }
                if (contains(question, column.alias()) && !value.equals(column.alias())) {
                    return column.name();
                }
            }
        }
        if (query.getDimensions() != null) {
            for (String dim : query.getDimensions()) {
                if (!dim.equals(query.getTimeColumn())) {
                    return dim;
                }
            }
            if (!query.getDimensions().isEmpty()) {
                return query.getDimensions().getFirst();
            }
        }
        return null;
    }

    private static String mentionedTime(String question, List<ColumnHint> columns) {
        if (columns == null) {
            return null;
        }
        for (ColumnHint column : columns) {
            if (!isDateColumn(column)) {
                continue;
            }
            if (contains(question, column.name()) || contains(question, column.alias())) {
                return column.name();
            }
        }
        return null;
    }

    private static String firstDateColumn(List<ColumnHint> columns) {
        if (columns == null) {
            return null;
        }
        for (ColumnHint column : columns) {
            if (isDateColumn(column)) {
                return column.name();
            }
        }
        return null;
    }

    private static boolean isDateColumn(ColumnHint column) {
        String name = column.name() == null ? "" : column.name().toLowerCase(Locale.ROOT);
        String alias = column.alias() == null ? "" : column.alias();
        return name.endsWith("date") || name.endsWith("day") || name.endsWith("time") || name.endsWith("_at")
                || alias.contains("日期") || alias.contains("时间");
    }

    private static void applyTimeRange(String question, AnalyticsQuery query, LocalDate today) {
        if (question.contains("近7天") || question.contains("最近7天")) {
            query.setTimeStart(today.minusDays(6).toString());
            query.setTimeEnd(today.toString());
        } else if (question.contains("近30天") || question.contains("最近30天")) {
            query.setTimeStart(today.minusDays(29).toString());
            query.setTimeEnd(today.toString());
        } else if (question.contains("近3个月") || question.contains("最近3个月")) {
            query.setTimeStart(today.minusMonths(3).toString());
            query.setTimeEnd(today.toString());
        } else if (question.contains("本月")) {
            YearMonth month = YearMonth.from(today);
            query.setTimeStart(month.atDay(1).toString());
            query.setTimeEnd(month.atEndOfMonth().toString());
        } else if (question.contains("上月")) {
            YearMonth month = YearMonth.from(today).minusMonths(1);
            query.setTimeStart(month.atDay(1).toString());
            query.setTimeEnd(month.atEndOfMonth().toString());
        } else if (question.contains("今年")) {
            query.setTimeStart(LocalDate.of(today.getYear(), 1, 1).toString());
            query.setTimeEnd(today.toString());
        } else if (question.contains("去年")) {
            int year = today.getYear() - 1;
            query.setTimeStart(LocalDate.of(year, 1, 1).toString());
            query.setTimeEnd(LocalDate.of(year, 12, 31).toString());
        }
    }

    private static String chartType(String question) {
        if (question.contains("双轴")) {
            return "dual_axis";
        }
        if (question.contains("堆叠")) {
            return "stacked_bar";
        }
        if (question.contains("饼图") || question.contains("占比图")) {
            return "pie";
        }
        if (question.contains("折线")) {
            return "line";
        }
        if (question.contains("柱状") || question.contains("柱形") || question.contains("条形")) {
            return "bar";
        }
        if (question.contains("表格")) {
            return "table";
        }
        if (question.contains("指标卡") || question.contains("KPI") || question.contains("kpi")) {
            return "kpi";
        }
        return null;
    }

    private static String grain(String question) {
        if (question.contains("按日") || question.contains("按天") || question.contains("每日")) {
            return "day";
        }
        if (question.contains("按周") || question.contains("每周")) {
            return "week";
        }
        if (question.contains("按月") || question.contains("每月")) {
            return "month";
        }
        return null;
    }

    private static boolean isComparison(String comparison) {
        return "mom".equals(comparison) || "yoy".equals(comparison) || "contribution".equals(comparison);
    }

    private static boolean contains(String question, String token) {
        return token != null && !token.isBlank() && question.contains(token);
    }

    static String normalize(String text) {
        if (text == null) {
            return "";
        }
        return text.replaceAll("[\\s，,。.;；！!？?]", "").toLowerCase(Locale.ROOT);
    }
}
