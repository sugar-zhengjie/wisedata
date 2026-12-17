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
    /** 结构化规则 JSON（筛选/关联等） */
    private String nodeConfigJson;
    private Long templateId;
    private String targetLayer;
    private String outputDatasetCode;
}
