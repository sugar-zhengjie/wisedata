package com.wisedata.core.dataset.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

@Data
public class DatasetRequest {

    private Long id;

    @NotBlank
    private String code;

    @NotBlank
    private String name;

    private String layer = "ODS";

    private Long domainId;

    private Long datasourceId;

    private String sourceRef;

    private String storageType;

    private String storageRef;

    private String remark;

    private List<DatasetColumnRequest> columns;
}
