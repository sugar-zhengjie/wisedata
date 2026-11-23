package com.wisedata.etl.flow.dto;

import lombok.Data;

@Data
public class FlowNodeRequest {

    private Long id;
    private String nodeKey;
    private String nodeName;
    private String nodeType;
    private Integer positionX;
    private Integer positionY;
    private String inputDatasetRefs;
    private String prompt;
    private Long templateId;
    private String targetLayer;
    private String outputDatasetCode;
}
