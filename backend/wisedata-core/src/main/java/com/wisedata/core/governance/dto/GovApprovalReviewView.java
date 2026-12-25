package com.wisedata.core.governance.dto;

import com.wisedata.core.entity.GovApproval;
import lombok.Builder;
import lombok.Data;

/**
 * 治理审批单 + 问数 DSL（AnalyticsQuery）与编译 SQL 预览，供审核人核对口径。
 */
@Data
@Builder
public class GovApprovalReviewView {
    private GovApproval approval;
    /** 指标名 / 流程名等 */
    private String title;
    /** 格式化的 AnalyticsQuery JSON */
    private String dslJson;
    /** SemanticQueryCompiler 产出的只读 SQL */
    private String sqlPreview;
    /** 无法编译或无关 DSL 时的说明 */
    private String compileNote;
}