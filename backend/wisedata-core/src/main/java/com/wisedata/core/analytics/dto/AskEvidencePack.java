package com.wisedata.core.analytics.dto;

import com.wisedata.core.analytics.AnalyticsSlotFiller;
import lombok.Builder;
import lombok.Value;

import java.util.ArrayList;
import java.util.List;

@Value
@Builder
public class AskEvidencePack {
    String originalQuestion;
    String standaloneQuery;
    @Builder.Default
    List<TableRef> tables = List.of();
    @Builder.Default
    List<String> columnNames = List.of();
    @Builder.Default
    List<AnalyticsProvenance.TermHit> termHits = List.of();
    @Builder.Default
    List<AnalyticsSlotFiller.MetricHint> metricHints = List.of();
    String catalogText;
    String evidenceSnippets;

    public boolean hasSchemaSignal() {
        return !tables.isEmpty() || !columnNames.isEmpty();
    }

    @Value
    @Builder
    public static class TableRef {
        Long datasetId;
        String datasetCode;
        String storageRef;
        String layer;
        /** 向量召回 RRF 融合分（越高越相关） */
        Double recallScore;
        /** 在召回排序中的名次，从 1 开始 */
        Integer recallRank;
    }

    public static AskEvidencePack empty(String question) {
        return AskEvidencePack.builder()
                .originalQuestion(question)
                .standaloneQuery(question)
                .tables(new ArrayList<>())
                .columnNames(new ArrayList<>())
                .build();
    }
}