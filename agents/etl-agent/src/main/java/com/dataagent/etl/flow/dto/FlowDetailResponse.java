package com.dataagent.etl.flow.dto;

import com.dataagent.core.entity.EtlFlowEdge;
import com.dataagent.core.entity.EtlFlowNode;
import lombok.Data;

import java.util.List;

@Data
public class FlowDetailResponse {

    private Long id;
    private String name;
    private String description;
    private Long outputDatasetId;
    private List<EtlFlowNode> nodes;
    private List<EtlFlowEdge> edges;
}
