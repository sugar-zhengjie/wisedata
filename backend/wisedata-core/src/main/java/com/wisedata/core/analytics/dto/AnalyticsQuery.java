package com.wisedata.core.analytics.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Data
public class AnalyticsQuery {
    private Long metricId;
    private String metricCode;
    private String metricName;
    private Long datasetId;
    private List<String> dimensions = new ArrayList<>();
    private List<AnalyticsFilter> filters = new ArrayList<>();
    private String timeColumn;
    private String timeGrain;
    private String timeStart;
    private String timeEnd;
    private String comparison;
    private String chartType;
    private String seriesField;
    private String sort;
    private Integer limit;
    private String question;
    /** 探索问数：直接按数仓列聚合，无需已发布指标 */
    private boolean exploreQuery;
    private List<AdHocMeasure> adHocMeasures = new ArrayList<>();
    /** 探索问数：维度物理列名 → GROUP BY 用表达式（如 ECOG 分层） */
    private Map<String, String> dimensionGroupExprs = new LinkedHashMap<>();
    /** 探索问数：完整 SELECT（多表 join 等），优先于单表 {@link #adHocMeasures} 编译 */
    private String exploreSqlOverride;
    /** 为 true 时：出图/BI/口径说明，但不将推断维度指标写入语义层、不触发入仓 */
    private boolean ephemeralAsk;
    /** 语义模型派生数据集 code（可选） */
    private String derivedDatasetCode;
    /** TABLE | DEFINED — 读物化表或按模型展开 */
    private String materializationMode;

    public AnalyticsQuery copy() {
        AnalyticsQuery copy = new AnalyticsQuery();
        copy.metricId = metricId;
        copy.metricCode = metricCode;
        copy.metricName = metricName;
        copy.datasetId = datasetId;
        copy.dimensions = dimensions == null ? new ArrayList<>() : new ArrayList<>(dimensions);
        copy.filters = new ArrayList<>();
        if (filters != null) {
            for (AnalyticsFilter filter : filters) {
                copy.filters.add(filter.copy());
            }
        }
        copy.timeColumn = timeColumn;
        copy.timeGrain = timeGrain;
        copy.timeStart = timeStart;
        copy.timeEnd = timeEnd;
        copy.comparison = comparison;
        copy.chartType = chartType;
        copy.seriesField = seriesField;
        copy.sort = sort;
        copy.limit = limit;
        copy.question = question;
        copy.exploreQuery = exploreQuery;
        copy.adHocMeasures = new ArrayList<>();
        if (adHocMeasures != null) {
            for (AdHocMeasure m : adHocMeasures) {
                copy.adHocMeasures.add(m.copy());
            }
        }
        copy.dimensionGroupExprs = dimensionGroupExprs == null
                ? new LinkedHashMap<>()
                : new LinkedHashMap<>(dimensionGroupExprs);
        copy.exploreSqlOverride = exploreSqlOverride;
        copy.ephemeralAsk = ephemeralAsk;
        copy.derivedDatasetCode = derivedDatasetCode;
        copy.materializationMode = materializationMode;
        return copy;
    }
}