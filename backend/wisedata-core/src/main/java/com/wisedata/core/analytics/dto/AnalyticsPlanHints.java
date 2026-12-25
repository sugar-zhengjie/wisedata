package com.wisedata.core.analytics.dto;

import lombok.Builder;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
public class AnalyticsPlanHints {
    @Builder.Default
    private List<AnalyticsProvenance.TermHit> termHits = new ArrayList<>();
    @Builder.Default
    private List<String> schemaColumnCandidates = new ArrayList<>();
    private String verifiedMatch;
}