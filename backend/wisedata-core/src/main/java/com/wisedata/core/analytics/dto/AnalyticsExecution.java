package com.wisedata.core.analytics.dto;

import com.wisedata.common.enums.AnalyticsDataSourceKind;
import com.wisedata.common.enums.AnalyticsDegradeCode;
import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Data
public class AnalyticsExecution {
    private boolean success;
    private boolean clarify;
    private boolean markVerified;
    private String message;
    private List<String> candidates = new ArrayList<>();
    private AnalyticsQuery query;
    private String sql;
    private String compareSql;
    private int rowCount;
    private ChartSpec chart;
    private Map<String, Object> insight = new LinkedHashMap<>();
    private String narrative;
    private AnalyticsDegradeCode degradeCode = AnalyticsDegradeCode.NONE;
    private String userMessage;
    private boolean rowPoliciesApplied;
    private AnalyticsProvenance provenance;
    private boolean mandatoryFilterApplied;
    /** 问数管线判定：需先入仓才能可靠回答 */
    private boolean requiresWarehouse;
    /** 可行性结论：OK / MISSING_SCHEMA / LAYER_NOT_READY / NEEDS_WAREHOUSE 等 */
    private String feasibilityOutcome;
    /** 澄清主因：PLAN_LLM_FAILED / COLUMN_NOT_FOUND 等 */
    private String clarifyCategory;
    /** 澄清补充（如低置信度表歧义），与主因分开展示 */
    private String clarifySecondaryCategory;
    private String clarifyPrimaryMessage;
    private String clarifySecondaryMessage;
    /** 指标 / 探索 DSL / SQL 覆盖 */
    private AnalyticsDataSourceKind dataSourceKind;
}
