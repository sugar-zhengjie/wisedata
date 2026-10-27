package com.dataagent.core.datasource.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class DatasourceRequest {

    private Long id;

    @NotBlank
    private String name;

    @NotBlank
    private String type;

    @NotBlank
    private String jdbcUrl;

    @NotBlank
    private String username;

    private String password;

    private String remark;

    private Boolean enabled = true;
}
