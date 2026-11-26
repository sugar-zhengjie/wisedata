package com.wisedata.core.warehouse.dto;

import lombok.Builder;
import lombok.Data;

/**
 * 问数前就绪评估结果：决定是直接问数还是先走建仓/ETL 规划。
 */
@Data
@Builder
public class AnalyticsReadinessDecision {

    public enum Outcome {
        /** 数据层满足，可进入 Analytics Agent */
        PROCEED,
        /** 需用户补充口径/维度 */
        CLARIFY,
        /** 需生成 ETL / 分层计划 */
        NEED_BUILD
    }

    private Outcome outcome;
    private WarehouseBuildPlan plan;
    /** REUSE 时推荐的数据集 ID，写入会话槽位 */
    private Long preferredDatasetId;
}