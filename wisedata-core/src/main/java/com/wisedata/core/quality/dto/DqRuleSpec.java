package com.wisedata.core.quality.dto;

import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
public class DqRuleSpec {
    private String id;
    private String type;
    private Long datasetId;
    private String column;
    private Double threshold;
    private String sql;
    private Map<String, Object> params;
}

@Data
class DqYamlDocument {
    private List<DqRuleSpec> rules;
}