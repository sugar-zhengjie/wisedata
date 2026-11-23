package com.wisedata.core.analytics.dto;

import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
@Builder
public class ChartSpec {
    private String chartType;
    private String title;
    private List<String> xField;
    private List<String> yField;
    private List<Map<String, Object>> data;
}