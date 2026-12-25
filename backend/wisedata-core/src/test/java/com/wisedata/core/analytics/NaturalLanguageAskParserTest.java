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
        assertThat(parsed.measures().stream().map(NaturalLanguageAskParser.ParsedMeasure::key))
                .containsExactlyInAnyOrder("rand_subj_cnt", "avg_age", "avg_bmi");
        assertThat(parsed.filters()).isNotEmpty();
        assertThat(parsed.filters().getFirst().op()).isEqualTo("isnotnull");
    }

    @Test
    void parsesPharmaQuestion2() {
        String q =
                "在**治疗组**中，生物标志物基线**阳性**（`demographics.biomarker_status = Positive`）受试者占比，"
                        + "并按 **ECOG 0–1 vs ≥2** 分层展示。";
        NaturalLanguageAskParser.ParsedAsk parsed = NaturalLanguageAskParser.parse(q);
        assertThat(parsed.dimensions()).containsExactly("ECOG 0–1 vs ≥2");
        assertThat(parsed.measures()).hasSize(1);
        assertThat(parsed.measures().getFirst().kind())
                .isEqualTo(NaturalLanguageAskParser.MeasureKind.BIOMARKER_POSITIVE_SHARE);
        assertThat(parsed.filters()).anyMatch(
                f -> "treatment_arm".equals(f.columnHint()) && "eq".equals(f.op()) && "Treatment".equals(f.valueHint()));
    }

    @Test
    void parsesPharmaQuestion5WithoutTreatmentFilter() {
        String q = "按 **MedDRA SOC**（`ae_soc`）汇总 AE 报告条数 Top 10，并分别给出治疗组与对照组计数。";
        NaturalLanguageAskParser.ParsedAsk parsed = NaturalLanguageAskParser.parse(q);
        assertThat(parsed.dimensions()).contains("MedDRA SOC", "治疗臂");
        assertThat(parsed.measures()).extracting(NaturalLanguageAskParser.ParsedMeasure::key)
                .contains("ae_report_cnt");
        assertThat(parsed.filters()).isEmpty();
    }

    @Test
    void parsesPharmaQuestion6() {
        String q = "标记为 **AESI**（`aesI_flag = Y`）的事件中，治疗相关（`related_flag = Y`）比例是多少？按治疗臂分列。";
        NaturalLanguageAskParser.ParsedAsk parsed = NaturalLanguageAskParser.parse(q);
        assertThat(parsed.dimensions()).contains("治疗臂");
        assertThat(parsed.measures()).extracting(NaturalLanguageAskParser.ParsedMeasure::key)
                .contains("event_share_pct");
        assertThat(parsed.filters()).anyMatch(f -> "aesI_flag".equals(f.columnHint()));
    }
}