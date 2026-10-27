package com.dataagent.core.model.dto;

import lombok.Data;

@Data
public class ModelExtraParams {

    private Double temperature;
    private Integer maxTokens;
    private Double topP;
    private Integer dimensions;
    private String vectorTableName;
    private Boolean enableThinking;
}
