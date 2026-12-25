package com.wisedata.etl.flow.dto;

import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import lombok.Data;

import java.util.List;

@Data
public class EtlAiDraftRequest {

    private String message;
    private String name;
    private List<Long> datasetIds;
    private Long flowId;
    /** 与问数就绪评估一致时可传入，避免重算 plan */
    private WarehouseBuildPlan plan;
    /** 与问数 {@link com.wisedata.core.warehouse.AnalyticsReadinessService#evaluate} 的 ragSearchQuery 对齐 */
    private String ragSearchQuery;
    /** 全量重生成：不传 currentGraph，整图替换原流程 */
    private Boolean replaceGraph;
}