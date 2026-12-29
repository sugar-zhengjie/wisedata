package com.wisedata.core.analytics;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NaturalLanguageAskParserTest {

    @Test
    void parsesPharmaQuestion1() {
        String q = "按**治疗臂**和**国家**，统计随机入组受试者人数、平均年龄与平均 BMI；仅包含已随机（`rand_date` 非空）的受试者。";
        NaturalLanguageAskParser.ParsedAsk parsed = NaturalLanguageAskParser.parse(q);
        assertThat(parsed.dimensions()).containsExactly("治疗臂", "国家");
        assertThat(parsed.measures()).hasSize(3);
        assertThat(parsed.measures().stream().map(NaturalLanguageAskParser.ParsedMeasure::kind))
                .containsExactlyInAnyOrder(
                        NaturalLanguageAskParser.MeasureKind.COUNT_DISTINCT,
                        NaturalLanguageAskParser.MeasureKind.AVG,
                        NaturalLanguageAskParser.MeasureKind.AVG);
        assertThat(parsed.filters()).anyMatch(f -> "rand_date".equals(f.columnHint()) && "isnotnull".equals(f.op()));
    }

    @Test
    void parsesPharmaQuestion2() {
        String q =
                "在**治疗组**中，生物标志物基线**阳性**（`demographics.biomarker_status = Positive`）受试者占比，"
                        + "并按 **ECOG 0–1 vs ≥2** 分层展示。";
        NaturalLanguageAskParser.ParsedAsk parsed = NaturalLanguageAskParser.parse(q);
        assertThat(parsed.dimensions()).containsExactly("ECOG 0–1 vs ≥2");
        assertThat(parsed.measures()).hasSize(1);
        assertThat(parsed.measures().getFirst().kind()).isEqualTo(NaturalLanguageAskParser.MeasureKind.RATIO);
        assertThat(parsed.measures().getFirst().flagColumn()).isEqualTo("biomarker_status");
        assertThat(parsed.filters()).isEmpty();
    }

    @Test
    void parsesPharmaQuestion5WithoutTreatmentFilter() {
        String q = "按 **MedDRA SOC**（`ae_soc`）汇总 AE 报告条数 Top 10，并分别给出治疗组与对照组计数。";
        NaturalLanguageAskParser.ParsedAsk parsed = NaturalLanguageAskParser.parse(q);
        assertThat(parsed.dimensions()).containsExactly("MedDRA SOC");
        assertThat(parsed.measures()).extracting(NaturalLanguageAskParser.ParsedMeasure::kind)
                .contains(NaturalLanguageAskParser.MeasureKind.COUNT_ROWS);
        assertThat(parsed.filters()).isEmpty();
    }

    @Test
    void parsesPharmaQuestion17ImbraveOrr() {
        String q = "按 **Child-Pugh A vs B** 分层，比较两臂的 **客观缓解率**（`objective_response = 1`）。";
        NaturalLanguageAskParser.ParsedAsk parsed = NaturalLanguageAskParser.parse(q);
        assertThat(parsed.dimensions()).containsExactly("Child-Pugh A vs B", "两臂");
        assertThat(NaturalLanguageAskParser.hasRatioIntent(q)).isTrue();
        assertThat(parsed.measures()).hasSize(1);
        assertThat(parsed.measures().getFirst().kind()).isEqualTo(NaturalLanguageAskParser.MeasureKind.RATIO);
        assertThat(parsed.measures().getFirst().flagColumn()).isEqualTo("objective_response");
        assertThat(parsed.filters()).noneMatch(f -> "objective_response".equals(f.columnHint()));
    }

    @Test
    void parsesPharmaQuestion6() {
        String q = "标记为 **AESI**（`aesI_flag = Y`）的事件中，治疗相关（`related_flag = Y`）比例是多少？按治疗臂分列。";
        NaturalLanguageAskParser.ParsedAsk parsed = NaturalLanguageAskParser.parse(q);
        assertThat(parsed.dimensions()).contains("治疗臂");
        assertThat(parsed.measures()).extracting(NaturalLanguageAskParser.ParsedMeasure::kind)
                .contains(NaturalLanguageAskParser.MeasureKind.RATIO);
        assertThat(parsed.measures().getFirst().flagColumn()).isEqualTo("related_flag");
        assertThat(parsed.filters()).anyMatch(f -> "aesI_flag".equals(f.columnHint()));
    }
}