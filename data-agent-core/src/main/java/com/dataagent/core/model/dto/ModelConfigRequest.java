package com.dataagent.core.model.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.Map;

@Data
public class ModelConfigRequest {

    private Long id;

    @NotBlank
    private String name;

    @NotBlank
    private String modelType;

    @NotBlank
    private String provider;

    private String baseUrl;

    private String apiKey;

    @NotBlank
    private String modelName;

    private Map<String, Object> extraParams;

    private Boolean isDefault = false;

    private Boolean enabled = true;
}
