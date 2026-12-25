package com.wisedata.core.analytics;

import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.semantic.SemanticService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 问数无法执行时，说明从问题读到的口径与可选的已发布指标（兜底澄清）。
 */
@Service
@RequiredArgsConstructor
public class MetricAskClarifyService {

    private final SemanticService semanticService;

    public ClarifyDetail explain(String question) {
        String text = question == null ? "" : question.trim();
        NaturalLanguageAskParser.ParsedAsk parsed = NaturalLanguageAskParser.parse(text);
        List<String> measures = parsed.measures().stream().map(NaturalLanguageAskParser.ParsedMeasure::label).toList();
        List<String> dimensions = parsed.dimensions();
        List<String> filters = formatFilters(parsed);
        List<SemMetric> published = semanticService.listPublishedMetrics();
        List<String> catalog = published.stream()
                .limit(20)
                .map(m -> label(m.getName(), m.getCode()))
                .toList();
        List<String> fuzzyHits = fuzzyPublishedHits(text, published);
        return new ClarifyDetail(measures, dimensions, filters, catalog, fuzzyHits, published.isEmpty());
    }

    public String formatUserMessage(String question, List<String> retrievalCandidates) {
        String text = question == null ? "" : question.trim();
        ClarifyDetail d = explain(question);
        StringBuilder sb = new StringBuilder();
        sb.append("暂无法自动执行该问数：规划器未能生成可编译的问数方案（已走 RAG+catalog 与通用探索）。"
                + "无已发布指标时也会登记语义草稿。");
        if (!d.measures().isEmpty() || !d.dimensions().isEmpty() || !d.filters().isEmpty()) {
            sb.append("\n\n已从问题识别的分析要素：");
            if (!d.dimensions().isEmpty()) {
                sb.append("\n- 维度：").append(String.join("、", d.dimensions()));
            }
            if (!d.measures().isEmpty()) {
                sb.append("\n- 指标：").append(String.join("、", d.measures()));
            }
            if (!d.filters().isEmpty()) {
                sb.append("\n- 筛选：").append(String.join("；", d.filters()));
            }
        } else {
            sb.append("\n\n请写明分组维度（如「按治疗臂和国家」）和要统计的指标（人数、平均年龄、BMI 等）。");
        }
        if (!d.fuzzyHits().isEmpty()) {
            sb.append("\n\n名称相近的已发布指标：").append(String.join("；", d.fuzzyHits()))
                    .append("。可直接在问题里写出指标全名以走语义层口径。");
        } else if (!d.noPublished() && !d.catalog().isEmpty()) {
            sb.append("\n\n也可选用已发布指标（节选）：").append(String.join("；", d.catalog()));
        }
        sb.append("\n\n请确认问题涉及的表与列已登记入仓，或点「再检查问数」；通过后「直接问数」。");
        if (retrievalCandidates != null && !retrievalCandidates.isEmpty()) {
            List<String> extra = retrievalCandidates.stream()
                    .filter(c -> d.fuzzyHits().stream().noneMatch(h -> h.contains(c)))
                    .limit(5)
                    .toList();
            if (!extra.isEmpty()) {
                sb.append("\n\n检索候选：").append(String.join("、", extra)).append("。");
            }
        }
        return sb.toString();
    }

    private static List<String> formatFilters(NaturalLanguageAskParser.ParsedAsk parsed) {
        List<String> filters = new ArrayList<>();
        for (NaturalLanguageAskParser.ParsedFilter pf : parsed.filters()) {
            if ("isnotnull".equalsIgnoreCase(pf.op())
                    && (pf.columnHint() != null && pf.columnHint().toLowerCase(Locale.ROOT).contains("rand"))) {
                filters.add("仅已随机受试者（rand_date 非空）");
            } else if ("eq".equalsIgnoreCase(pf.op())
                    && "treatment_arm".equalsIgnoreCase(pf.columnHint())
                    && "Treatment".equalsIgnoreCase(pf.valueHint())) {
                filters.add("治疗组（treatment_arm = Treatment）");
            } else {
                filters.add(pf.columnHint() + " " + pf.op()
                        + (StringUtils.hasText(pf.valueHint()) ? " " + pf.valueHint() : ""));
            }
        }
        return filters;
    }

    private static List<String> fuzzyPublishedHits(String question, List<SemMetric> published) {
        if (!StringUtils.hasText(question) || published.isEmpty()) {
            return List.of();
        }
        String q = question.toLowerCase(Locale.ROOT);
        List<String> hits = new ArrayList<>();
        for (SemMetric m : published) {
            if (m.getName() != null && q.contains(m.getName().toLowerCase(Locale.ROOT))) {
                hits.add(label(m.getName(), m.getCode()));
            } else if (m.getCode() != null && q.contains(m.getCode().toLowerCase(Locale.ROOT))) {
                hits.add(label(m.getName(), m.getCode()));
            }
        }
        if (hits.size() > 5) {
            return hits.subList(0, 5);
        }
        return hits;
    }

    private static String label(String name, String code) {
        if (StringUtils.hasText(name) && StringUtils.hasText(code)) {
            return name + " (" + code + ")";
        }
        return StringUtils.hasText(name) ? name : code;
    }

    public record ClarifyDetail(
            List<String> measures,
            List<String> dimensions,
            List<String> filters,
            List<String> catalog,
            List<String> fuzzyHits,
            boolean noPublished) {
    }
}