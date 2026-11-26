package com.wisedata.etl.flow.dto;

import lombok.Data;

import java.util.List;

@Data
public class FlowSaveRequest {

    private Long id;
    private String name;
    private String description;
    private Long outputDatasetId;
    private List<FlowNodeRequest> nodes;
    private List<FlowEdgeRequest> edges;
    /** 由问数规划器创建草案时写入，用于 ETL 完成后续跑问数 */
    private String sourceSessionKey;
}
