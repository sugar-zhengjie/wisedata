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

/** 从自然语言问数问题拆维度、度量与筛选（不依赖已发布指标）。 */
public final class NaturalLanguageAskParser {

    private static final Pattern STAR_DIM = Pattern.compile("\\*\\*([^*]+)\\*\\*");

    private NaturalLanguageAskParser() {
    }

    public record ParsedAsk(List<String> dimensions, List<ParsedMeasure> measures, List<ParsedFilter> filters) {
    }

    public record ParsedMeasure(String key, String label, MeasureKind kind) {
    }

    public enum MeasureKind {
        COUNT_DISTINCT_SUBJECT, AVG_AGE, AVG_BMI, BIOMARKER_POSITIVE_SHARE, COUNT_EVENT_ROWS, EVENT_FLAG_SHARE, OTHER
    }

    public record ParsedFilter(String columnHint, String op, String valueHint) {
    }

    public static ParsedAsk parse(String question) {
        String text = question == null ? "" : question.trim();
        return new ParsedAsk(inferDimensions(text), inferMeasures(text), inferFilters(text));
    }

    private static List<String> inferDimensions(String text) {
        LinkedHashSet<String> dims = new LinkedHashSet<>();
        int by = text.indexOf('按');
        if (by >= 0) {
            int end = indexOfClauseEnd(text, by);
            String clause = text.substring(by, end);
            Matcher star = STAR_DIM.matcher(clause);
            while (star.find()) {
                String d = star.group(1).trim();
                if (d.length() >= 2 && d.length() <= 32) {
                    dims.add(d);
                }
            }
            if (dims.isEmpty()) {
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
                    String d = normalizeDimLabel(part);
                    if (d.length() >= 2 && d.length() <= 32) {
                        dims.add(d);
                    }
                }
            }
        }
        if (wantsTreatmentArmBreakdown(text)) {
            dims.add("治疗臂");
        }
        return List.copyOf(dims);
    }

    private static String normalizeDimLabel(String part) {
        String d = part.replaceAll("[*\\s]", "").trim();
        d = d.replace("分列", "").replace("交叉", "").trim();
        if (d.contains("治疗臂")) {
            return "治疗臂";
        }
        return d;
    }

    private static boolean wantsTreatmentArmBreakdown(String text) {
        return text.contains("对照组")
                || text.contains("治疗臂分列")
                || text.contains("按治疗臂")
                || (text.contains("治疗组") && (text.contains("对照") || text.contains("与对照") || text.contains("和对照")));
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

    private static List<ParsedMeasure> inferMeasures(String text) {
        LinkedHashMap<String, ParsedMeasure> byKey = new LinkedHashMap<>();
        if (text.contains("人数") || text.contains("例数")) {
            if (text.contains("随机") || text.contains("入组")) {
                putMeasure(byKey, "rand_subj_cnt", "随机入组受试者人数", MeasureKind.COUNT_DISTINCT_SUBJECT);
            }
        }
        if (text.contains("平均年龄") || text.matches("(?s).*平均\\s*年龄.*")) {
            putMeasure(byKey, "avg_age", "平均年龄", MeasureKind.AVG_AGE);
        }
        if (text.toUpperCase(Locale.ROOT).contains("BMI") || text.contains("平均 BMI") || text.contains("平均BMI")) {
            putMeasure(byKey, "avg_bmi", "平均 BMI", MeasureKind.AVG_BMI);
        }
        if ((text.contains("占比") || text.contains("比例") || text.contains("比率"))
                && text.contains("受试者")
                && (text.contains("阳性") || text.contains("标志物") || text.contains("biomarker"))) {
            putMeasure(byKey, "biomarker_pos_share", "生物标志物阳性受试者占比", MeasureKind.BIOMARKER_POSITIVE_SHARE);
        }
        String upper = text.toUpperCase(Locale.ROOT);
        if (text.contains("报告条数")
                || (text.contains("条数") && (upper.contains("AE") || text.contains("不良事件")))
                || (text.contains("汇总") && (text.contains("ae_soc") || upper.contains("MEDDRA")))) {
            putMeasure(byKey, "ae_report_cnt", "AE报告条数", MeasureKind.COUNT_EVENT_ROWS);
        }
        if ((text.contains("比例") || text.contains("占比") || text.contains("比率"))
                && !byKey.containsKey("biomarker_pos_share")) {
            String label = text.contains("治疗相关") ? "治疗相关事件比例" : "事件比例";
            putMeasure(byKey, "event_share_pct", label, MeasureKind.EVENT_FLAG_SHARE);
        }
        return new ArrayList<>(byKey.values());
    }

    private static void putMeasure(Map<String, ParsedMeasure> byKey, String key, String label, MeasureKind kind) {
        byKey.putIfAbsent(key, new ParsedMeasure(key, label, kind));
    }

    private static List<ParsedFilter> inferFilters(String text) {
        List<ParsedFilter> filters = new ArrayList<>();
        if ((text.contains("rand_date") || text.contains("已随机") || text.contains("随机入组"))
                && (text.contains("非空") || text.contains("rand_date"))) {
            filters.add(new ParsedFilter("rand_date", "isnotnull", null));
        }
        if (text.contains("治疗组") && !text.contains("治疗臂") && !wantsTreatmentArmBreakdown(text)) {
            filters.add(new ParsedFilter("treatment_arm", "eq", "Treatment"));
        }
        if (text.contains("≥3") || text.contains(">=3") || (text.contains("3级") && text.contains("AE"))) {
            filters.add(new ParsedFilter("ae_grade", "gte", "3"));
        }
        if (text.contains("剂量中断") || text.contains("dose_interruption")) {
            filters.add(new ParsedFilter("dose_interruption_flag", "eq", "Y"));
        }
        for (QuestionBacktickParser.EqPred pred : QuestionBacktickParser.parseEquals(text)) {
            filters.add(new ParsedFilter(pred.column(), "eq", pred.value()));
        }
        return filters;
    }

    /** 明显是探索问数形态（不应被「未发布指标」一句话挡死）。 */
    public static boolean looksLikeExploreShape(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        ParsedAsk parsed = parse(text);
        if (!parsed.measures().isEmpty() || !parsed.dimensions().isEmpty()) {
            return true;
        }
        if (!QuestionBacktickParser.parseEquals(text).isEmpty()) {
            return true;
        }
        return text.contains("比例") || text.contains("占比") || text.contains("条数")
                || text.contains("汇总") || text.contains("按");
    }

    public static boolean looksLikeMultiMeasureAggregate(ParsedAsk parsed) {
        if (parsed == null || parsed.measures().isEmpty()) {
            return false;
        }
        if (!parsed.dimensions().isEmpty()) {
            return true;
        }
        return parsed.measures().stream()
                .anyMatch(m -> m.kind() == MeasureKind.EVENT_FLAG_SHARE);
    }
}