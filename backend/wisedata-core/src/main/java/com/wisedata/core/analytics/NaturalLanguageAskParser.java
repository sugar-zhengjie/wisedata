package com.wisedata.core.analytics;

import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从问句拆出维度标签、聚合意图与反引号条件。仅用语序/标点/加粗/反引号等结构，不设领域词表。
 */
public final class NaturalLanguageAskParser {

    private static final Pattern STAR_SEGMENT = Pattern.compile("\\*\\*([^*]+)\\*\\*");
    private static final Pattern COMPARE_GROUP = Pattern.compile("比较([^，。；\\n]{1,40}?)(?:的|$)");
    private static final Pattern BACKTICK_NOT_NULL =
            Pattern.compile("`\\s*([a-zA-Z_][a-zA-Z0-9_.]*)\\s+非空\\s*`");
    private static final Pattern PHRASE_AVG = Pattern.compile("平均\\s*([^，。；、\\n]{1,32})");
    private static final Pattern PHRASE_COUNT =
            Pattern.compile("(?:去重\\s*)?(?:人数|例数|计数)(?=[，。；、\\s及与]|$)");

    private NaturalLanguageAskParser() {
    }

    public record ParsedAsk(List<String> dimensions, List<ParsedMeasure> measures, List<ParsedFilter> filters) {
    }

    /** 与物理列无关的聚合意图，列名由规划器结合元数据解析。 */
    public enum MeasureKind {
        COUNT_DISTINCT, AVG, COUNT_ROWS, RATIO, OTHER
    }

    public record ParsedMeasure(String key, String label, MeasureKind kind, String flagColumn, String flagValue) {
        public ParsedMeasure(String key, String label, MeasureKind kind) {
            this(key, label, kind, null, null);
        }
    }

    public record ParsedFilter(String columnHint, String op, String valueHint) {
    }

    public static ParsedAsk parse(String question) {
        String text = question == null ? "" : question.trim();
        LinkedHashSet<String> dims = new LinkedHashSet<>();
        collectDimensions(text, dims);
        return new ParsedAsk(List.copyOf(dims), inferMeasures(text, dims), inferFilters(text));
    }

    private static void collectDimensions(String text, LinkedHashSet<String> dims) {
        collectDimensionsFromByClause(text, dims);
        collectDimensionsFromComparisonPhrase(text, dims);
        collectGroupingDimensionsFromBySuffix(text, dims);
    }

    private static void collectDimensionsFromByClause(String text, LinkedHashSet<String> dims) {
        int by = text.indexOf('按');
        if (by < 0) {
            return;
        }
        int end = indexOfClauseEnd(text, by);
        String clause = text.substring(by, end);
        Matcher star = STAR_SEGMENT.matcher(clause);
        while (star.find()) {
            maybeAddDimension(dims, star.group(1).trim());
        }
        if (!dims.isEmpty()) {
            return;
        }
        String raw = clause.replaceFirst("^按", "").trim();
        int paren = raw.indexOf('（');
        if (paren > 0) {
            raw = raw.substring(0, paren).trim();
        }
        int backtick = raw.indexOf('`');
        if (backtick > 0) {
            raw = raw.substring(0, backtick).trim();
        }
        for (String part : raw.replace("与", "、").replace("和", "、").split("、")) {
            maybeAddDimension(dims, part);
        }
    }

    private static void collectGroupingDimensionsFromBySuffix(String text, LinkedHashSet<String> dims) {
        Matcher m = Pattern.compile("按\\s*\\*\\*?([^*\\n，。；]+?)\\*\\*?\\s*(分列|分组|分层)").matcher(text);
        if (!m.find()) {
            m = Pattern.compile("按\\s*([^\\n，。；`]+?)\\s*(分列|分组|分层)").matcher(text);
            if (!m.find()) {
                return;
            }
        }
        maybeAddDimension(dims, m.group(1));
    }

    private static void collectDimensionsFromComparisonPhrase(String text, LinkedHashSet<String> dims) {
        if (!mentionsCrossGroupComparison(text)) {
            return;
        }
        Matcher m = COMPARE_GROUP.matcher(text);
        if (!m.find()) {
            return;
        }
        maybeAddDimension(dims, m.group(1).trim());
    }

    private static void maybeAddDimension(LinkedHashSet<String> dims, String raw) {
        if (!StringUtils.hasText(raw)) {
            return;
        }
        String d = raw.replaceAll("\\*+", "").trim();
        int fullParen = d.indexOf('（');
        if (fullParen > 0) {
            d = d.substring(0, fullParen).trim();
        }
        int asciiParen = d.indexOf('(');
        if (asciiParen > 0 && d.indexOf(')') > asciiParen) {
            d = d.substring(0, asciiParen).trim();
        }
        d = d.replace("分列", "").replace("交叉", "").replace("分组", "").replace("分层", "").trim();
        if (d.length() < 2 || d.length() > 48) {
            return;
        }
        if (classifyAggregateIntent(d) != null) {
            return;
        }
        dims.add(d);
    }

    private static boolean mentionsCrossGroupComparison(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        return text.contains("比较") || text.contains("对比") || text.contains("分别")
                || lower.contains(" vs ");
    }

    private static int indexOfClauseEnd(String text, int from) {
        for (int i = from; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '，' || c == ',' || c == '；' || c == ';' || c == '。' || c == '\n') {
                return i;
            }
        }
        return text.length();
    }

    private static List<ParsedMeasure> inferMeasures(String text, LinkedHashSet<String> dimensions) {
        LinkedHashMap<String, ParsedMeasure> byKey = new LinkedHashMap<>();
        LinkedHashSet<String> labels = new LinkedHashSet<>();

        Matcher star = STAR_SEGMENT.matcher(text);
        while (star.find()) {
            String seg = star.group(1).trim();
            if (!dimensionLabelsContain(dimensions, seg)) {
                labels.add(seg);
            }
        }
        Matcher avg = PHRASE_AVG.matcher(text);
        while (avg.find()) {
            labels.add("平均" + avg.group(1).trim());
        }
        Matcher cnt = PHRASE_COUNT.matcher(text);
        while (cnt.find()) {
            String phrase = cnt.group().trim();
            if (phrase.length() >= 2) {
                labels.add(phrase);
            }
        }
        if (text.contains("条数") || text.contains("行数")) {
            labels.add(text.contains("条数") ? "条数" : "行数");
        }

        EqFlag ratioNum = ratioNumeratorFromBackticks(text);

        for (String label : labels) {
            MeasureKind kind = classifyAggregateIntent(label);
            if (kind == null) {
                continue;
            }
            if (kind == MeasureKind.RATIO) {
                if (ratioNum.column() == null) {
                    continue;
                }
                putMeasure(byKey, measureKey(MeasureKind.RATIO, label), label, MeasureKind.RATIO, ratioNum.column(),
                        ratioNum.value());
                continue;
            }
            putMeasure(byKey, measureKey(kind, label), label, kind);
        }

        if (hasRatioIntent(text) && ratioNum.column() != null
                && byKey.values().stream().noneMatch(m -> m.kind() == MeasureKind.RATIO)) {
            String label = ratioLabelFromText(text, labels);
            putMeasure(byKey, measureKey(MeasureKind.RATIO, label), label, MeasureKind.RATIO, ratioNum.column(),
                    ratioNum.value());
        }

        return new ArrayList<>(byKey.values());
    }

    private static boolean dimensionLabelsContain(LinkedHashSet<String> dimensions, String segment) {
        String norm = segment.replaceAll("\\*+", "").trim();
        for (String d : dimensions) {
            if (d.equals(segment) || d.equals(norm)) {
                return true;
            }
        }
        return false;
    }

    /** 根据标签字面判断是否像聚合描述（通用副词/运算词，不绑定业务名词）。 */
    private static MeasureKind classifyAggregateIntent(String label) {
        if (!StringUtils.hasText(label)) {
            return null;
        }
        if (label.contains("平均")) {
            return MeasureKind.AVG;
        }
        if (label.contains("条数") || label.contains("行数")) {
            return MeasureKind.COUNT_ROWS;
        }
        if (label.contains("人数") || label.contains("例数") || label.contains("计数") || label.contains("去重")) {
            return MeasureKind.COUNT_DISTINCT;
        }
        if (label.contains("占比") || label.contains("比例") || label.contains("比率") || label.endsWith("率")
                || label.contains("%")) {
            return MeasureKind.RATIO;
        }
        return null;
    }

    /** 问句是否表达比率/占比类聚合（含加粗以「率」结尾的指标名等，不绑定业务专名）。 */
    static boolean hasRatioIntent(String text) {
        if (text.contains("占比") || text.contains("比例") || text.contains("比率")
                || (text.contains("%") && !text.contains("概率"))) {
            return true;
        }
        Matcher m = STAR_SEGMENT.matcher(text);
        while (m.find()) {
            if (classifyAggregateIntent(m.group(1).trim()) == MeasureKind.RATIO) {
                return true;
            }
        }
        return false;
    }

    private static String ratioLabelFromText(String text, LinkedHashSet<String> labels) {
        for (String label : labels) {
            if (classifyAggregateIntent(label) == MeasureKind.RATIO) {
                return label;
            }
        }
        Matcher m = STAR_SEGMENT.matcher(text);
        while (m.find()) {
            String seg = m.group(1).trim();
            if (classifyAggregateIntent(seg) == MeasureKind.RATIO) {
                return seg;
            }
        }
        if (text.contains("占比")) {
            return "占比";
        }
        if (text.contains("比例")) {
            return "比例";
        }
        return "比率";
    }

    private static String measureKey(MeasureKind kind, String label) {
        String slug = label.replaceAll("[^a-zA-Z0-9\u4e00-\u9fff]+", "_").toLowerCase(Locale.ROOT);
        if (slug.length() > 40) {
            slug = slug.substring(0, 40);
        }
        return kind.name().toLowerCase(Locale.ROOT) + "_" + slug;
    }

    private static void putMeasure(Map<String, ParsedMeasure> byKey, String key, String label, MeasureKind kind) {
        byKey.putIfAbsent(key, new ParsedMeasure(key, label, kind));
    }

    private static void putMeasure(Map<String, ParsedMeasure> byKey, String key, String label, MeasureKind kind,
                                   String flagColumn, String flagValue) {
        byKey.putIfAbsent(key, new ParsedMeasure(key, label, kind, flagColumn, flagValue));
    }

    private record EqFlag(String column, String value) {
    }

    static String normalizeColumnHint(String column) {
        if (!StringUtils.hasText(column)) {
            return column;
        }
        int dot = column.lastIndexOf('.');
        return dot >= 0 ? column.substring(dot + 1) : column;
    }

    private static EqFlag ratioNumeratorFromBackticks(String text) {
        List<QuestionBacktickParser.EqPred> preds = QuestionBacktickParser.parseEquals(text);
        if (preds.isEmpty()) {
            return new EqFlag(null, null);
        }
        QuestionBacktickParser.EqPred pred = preds.get(preds.size() - 1);
        return new EqFlag(normalizeColumnHint(pred.column()), pred.value());
    }

    private static List<ParsedFilter> inferFilters(String text) {
        List<ParsedFilter> filters = new ArrayList<>();
        Matcher notNull = BACKTICK_NOT_NULL.matcher(text);
        while (notNull.find()) {
            filters.add(new ParsedFilter(normalizeColumnHint(notNull.group(1)), "isnotnull", null));
        }
        for (QuestionBacktickParser.EqPred pred : QuestionBacktickParser.parseEquals(text)) {
            if (isRatioNumeratorFilter(text, pred)) {
                continue;
            }
            filters.add(new ParsedFilter(normalizeColumnHint(pred.column()), "eq", pred.value()));
        }
        return filters;
    }

    private static boolean isRatioNumeratorFilter(String text, QuestionBacktickParser.EqPred pred) {
        if (!hasRatioIntent(text)) {
            return false;
        }
        EqFlag numerator = ratioNumeratorFromBackticks(text);
        return StringUtils.hasText(numerator.column())
                && numerator.column().equalsIgnoreCase(normalizeColumnHint(pred.column()));
    }

    public static boolean looksLikeExploreShape(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        ParsedAsk parsed = parse(text);
        return !parsed.measures().isEmpty()
                || !parsed.dimensions().isEmpty()
                || !QuestionBacktickParser.parseEquals(text).isEmpty()
                || text.contains("按")
                || text.indexOf('`') >= 0;
    }

    public static boolean looksLikeMultiMeasureAggregate(ParsedAsk parsed) {
        if (parsed == null || parsed.measures().isEmpty()) {
            return false;
        }
        if (!parsed.dimensions().isEmpty()) {
            return true;
        }
        return parsed.measures().stream().anyMatch(m -> m.kind() == MeasureKind.RATIO);
    }
}