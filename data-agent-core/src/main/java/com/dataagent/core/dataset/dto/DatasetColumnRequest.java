package com.dataagent.core.dataset.dto;

import lombok.Data;

@Data
public class DatasetColumnRequest {

    private String columnName;
    private String columnAlias;
    private String columnType;
    private Boolean nullableFlag = true;
    private String columnComment;
    private Integer ordinalPos;
}
