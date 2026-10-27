package com.dataagent.etl.agent.dto;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class NormalizedQueryResult {

    private String originalQuery;
    private String canonicalQuery;
    private String clarifiedIntent;
    private List<ResolvedTerm> resolvedTerms;
    private List<TimeRange> timeRanges;
    private String notes;

    @Data
    @Builder
    public static class ResolvedTerm {
        private String term;
        private String definition;
        private String mapping;
    }

    @Data
    @Builder
    public static class TimeRange {
        private String expression;
        private String start;
        private String end;
    }
}
