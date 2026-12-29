package com.wisedata.core.warehouse.dto;

import lombok.Builder;
import lombok.Data;
import lombok.extern.jackson.Jacksonized;

import java.util.List;
import java.util.Map;

@Data
@Builder
@Jacksonized
public class WarehouseBuildPlan {
    private String action;
    private Long startDatasetId;
    private String startLayer;
    private List<String> skipLayers;
    private List<String> missingLayers;
    /** 问数/提示词需要的分层链路（含上游），如 [ODS,DWD,DWS] */
    private List<String> targetLayers;
    /** 仅需 ETL 加工的分层（未复用的目标层） */
    private List<String> buildLayers;
    /** 已存在、可直接复用的分层 → 数据集 ID */
    private Map<String, Long> reuseDatasetByLayer;
    private double confidence;
    private boolean needClarify;
    private String clarifyHint;
    private List<String> evidence;
    /** 用户指定的报表图形：bar / line / pie；空表示按结果自动匹配 */
    private String biChartType;
    private String biChartDimension;
    private String biChartMeasure;
    private boolean biChartSpecified;
    /** CLEANING_TO_DWD | ANALYTICS_DETAIL | ANALYTICS_AGGREGATE */
    private String warehouseIntent;
}