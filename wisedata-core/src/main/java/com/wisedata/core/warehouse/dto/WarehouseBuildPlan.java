package com.wisedata.core.warehouse.dto;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class WarehouseBuildPlan {
    private String action;
    private Long startDatasetId;
    private String startLayer;
    private List<String> skipLayers;
    private List<String> missingLayers;
    private double confidence;
    private boolean needClarify;
    private String clarifyHint;
    private List<String> evidence;
}