package com.wisedata.etl.planning;

import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
@Builder
public class EtlPlanningContext {

    private List<Map<String, Object>> datasets;
    private List<String> schemaSnippets;
    private List<String> ragEvidence;
    private List<String> businessTerms;
    private List<String> semanticHints;
}