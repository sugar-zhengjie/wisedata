package com.wisedata.core.analytics.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
@Builder
public class ChartSpec {
    private String chartType;
    private String title;
    /** Jackson 会把 getXField() 收成 xfield，前后端统一用 xField。 */
    @JsonProperty("xField")
    @JsonAlias({"xfield", "XField"})
    private List<String> xField;
    @JsonProperty("yField")
    @JsonAlias({"yfield", "YField"})
    private List<String> yField;
    @JsonProperty("seriesField")
    private String seriesField;
    private String sort;
    private List<Map<String, Object>> data;
}