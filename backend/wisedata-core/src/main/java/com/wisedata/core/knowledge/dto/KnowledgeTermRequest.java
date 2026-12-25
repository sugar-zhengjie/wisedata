package com.wisedata.core.knowledge.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class KnowledgeTermRequest {

    private Long id;

    @NotBlank
    private String term;

    @NotBlank
    private String definition;

    private String synonyms;
    private String metricCode;
    /** METRIC | COLUMN */
    private String targetType = "COLUMN";
    private Integer priority = 0;
    private Long datasetId;
    private String columnName;
    private String tableName;
    private String agentId;
    private Boolean enabled = true;
}
