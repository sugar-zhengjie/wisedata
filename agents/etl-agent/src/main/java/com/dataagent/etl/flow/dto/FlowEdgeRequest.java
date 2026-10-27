package com.dataagent.etl.flow.dto;

import lombok.Data;

@Data
public class FlowEdgeRequest {

    private String fromNodeKey;
    private String toNodeKey;
}
