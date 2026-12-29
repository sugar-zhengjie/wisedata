package com.wisedata.server.bi;

import com.wisedata.common.enums.AnalyticsDataSourceKind;
import com.wisedata.core.analytics.dto.AnalyticsProvenance;
import com.wisedata.core.analytics.dto.ChartSpec;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class BiChartCard {
    private String id;
    private Long reportId;
    private String sessionKey;
    private String question;
    private String title;
    private String chartType;
    /** chart_spec：问数结果；dataset_preview：ETL 输出数据集 */
    private String source;
    private LocalDateTime createdAt;
    private ChartSpec chart;
    private String narrative;
    private com.wisedata.core.analytics.dto.AnalyticsQuery query;
    private String cronExpr;
    private String error;
    private AnalyticsProvenance provenance;
    private String sql;
    private String compareSql;
    private AnalyticsDataSourceKind dataSourceKind;
    private String degradeCode;
}
