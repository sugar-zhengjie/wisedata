package com.wisedata.core.semantic.dto;

import com.wisedata.core.entity.SemDimension;
import com.wisedata.core.entity.SemMetric;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class SemanticDeriveResult {
    private Long sourceDimensionId;
    private Long sourceMetricId;
    private SemMetric metric;
    private SemDimension dimension;
    private int bindingsCopied;
}