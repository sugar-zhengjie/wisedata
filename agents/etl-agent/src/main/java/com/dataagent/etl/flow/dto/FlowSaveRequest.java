package com.dataagent.etl.flow.dto;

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
}
