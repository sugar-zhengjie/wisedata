package com.dataagent.core.knowledge.dto;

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
    private Long datasetId;
    private String columnName;
    private String tableName;
    private String agentId;
    private Boolean enabled = true;
}
