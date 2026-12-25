package com.wisedata.core.semantic.dto;

import lombok.Data;

/**
 * 从指标派生维度（原指标保留）。
 */
@Data
public class DeriveDimensionFromMetricRequest {
    private String code;
    private String name;
}