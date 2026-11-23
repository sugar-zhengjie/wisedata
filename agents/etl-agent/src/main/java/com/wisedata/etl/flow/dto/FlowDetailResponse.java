package com.wisedata.etl.flow.dto;

import com.wisedata.core.entity.EtlFlowEdge;
import com.wisedata.core.entity.EtlFlowNode;
import lombok.Data;

import java.util.List;

@Data
public class FlowDetailResponse {

    private Long id;
    private String name;
    private String description;
    private Long outputDatasetId;
    private String status;
    private List<EtlFlowNode> nodes;
    private List<EtlFlowEdge> edges;
}
