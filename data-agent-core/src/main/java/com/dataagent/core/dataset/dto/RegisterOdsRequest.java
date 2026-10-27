package com.dataagent.core.dataset.dto;

import lombok.Data;

@Data
public class RegisterOdsRequest {

    private Long datasourceId;
    private String sourceTable;
    private String code;
    private String name;
    private String remark;
}
