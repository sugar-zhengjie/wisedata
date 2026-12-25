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
    /** 画布侧 AI「清洗目标」编辑结果（可选，保存流程时写入） */
    private String lastPlanningMessage;
    /** true：AI 全量替换构图落库，不做严格结构化/列链路校验（用户随后在画布补全） */
    private Boolean aiReplaceGraph;
}
