package com.wisedata.core.semantic.dto;

import lombok.Data;

/**
 * 从维度派生指标（原维度保留）。
 */
@Data
public class DeriveMetricFromDimensionRequest {
    /**
     * FLAG_COUNT_DISTINCT — 标志列 + COUNT(DISTINCT grainColumn) + 业务限定 flagColumn=flagValue；
     * FLAG_COUNT_ROWS — COUNT(*) + 同上限定；
     * NUMERIC_SUM — SUM(维度绑定列)；
     * NUMERIC_COUNT_DISTINCT — COUNT(DISTINCT 维度绑定列)。
     */
    private String template;
    private String code;
    private String name;
    /** 去重计数主键列，默认 patient_id */
    private String grainColumn;
    /** 标志列取值，默认 Y */
    private String flagValue;
    /** 覆盖维度绑定列作为标志列 */
    private String flagColumn;
}