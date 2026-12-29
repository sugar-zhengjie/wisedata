package com.wisedata.core.analytics.dto;

import lombok.Data;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Data
public class AnalyticsProvenance {
    private Long metricId;
    private String metricCode;
    private String metricName;
    private Long datasetId;
    private String datasetCode;
    private String datasetName;
    private String warehouseTable;
    private List<String> dimensions = new ArrayList<>();
    private List<AnalyticsFilter> filters = new ArrayList<>();
    private String timeColumn;
    private String timeGrain;
    private String timeStart;
    private String timeEnd;
    /** none | exact | prefix */
    private String verifiedMatch = "none";
    private List<TermHit> termHits = new ArrayList<>();
    private List<String> schemaCandidatesUsed = new ArrayList<>();
    private boolean mandatoryFilterApplied;
    private boolean rowPoliciesApplied;
    /** OK | WARN | BLOCK */
    private String dqStatus = "OK";
    private List<String> dqMessages = new ArrayList<>();
    private String compiledAt = Instant.now().toString();
    private String compiledSql;
    private String expressionKind;
    private String derivedDatasetCode;
    private List<String> metricDependencies = new ArrayList<>();

    @Data
    public static class TermHit {
        private Long termId;
        private String term;
        private String targetType;
        private String metricCode;
        private String columnName;
        private Long datasetId;
    }
}