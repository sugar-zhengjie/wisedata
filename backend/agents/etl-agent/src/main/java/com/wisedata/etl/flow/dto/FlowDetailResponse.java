package com.wisedata.etl.flow.dto;

import com.wisedata.core.entity.EtlFlowEdge;
import com.wisedata.core.entity.EtlFlowNode;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class FlowDetailResponse {

    private Long id;
    private String name;
    private String description;
    private Long outputDatasetId;
    private String status;
    /** 最近一次清洗目标（可编辑后用于 AI 重新生成） */
    private String lastPlanningMessage;
    private List<EtlFlowNode> nodes;
    private List<EtlFlowEdge> edges;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
