package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AnalyticsDegradeCode;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.config.AnalyticsProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AnalyticsQualityGate {

    private final DatasetProfileService datasetProfileService;
    private final AnalyticsProperties analyticsProperties;

    public QualityAssessment assess(AnalyticsQuery query, int resultRows) {
        List<String> warnings = new ArrayList<>();
        if (query.getDatasetId() == null) {
            return new QualityAssessment(false, warnings);
        }
        Map<String, Object> profile = datasetProfileService.describe(query.getDatasetId(), Math.max(50, resultRows));
        int sampleRows = profile.get("sampleRows") instanceof Number n ? n.intValue() : 0;
        boolean compared = "mom".equals(query.getComparison()) || "yoy".equals(query.getComparison())
                || "contribution".equals(query.getComparison());
        if (compared && sampleRows < analyticsProperties.getQualityMinSampleRows()) {
            warnings.add("样本仅 " + sampleRows + " 行，对比结论可能不可靠");
        }
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> columns = profile.get("columns") instanceof List<?> list
                ? (List<Map<String, Object>>) list
                : List.of();
        for (String dim : query.getDimensions() == null ? List.<String>of() : query.getDimensions()) {
            for (Map<String, Object> col : columns) {
                if (!dim.equals(col.get("column"))) {
                    continue;
                }
                double nullRate = col.get("nullRate") instanceof Number nr ? nr.doubleValue() : 0d;
                int distinct = col.get("distinctInSample") instanceof Number d ? d.intValue() : 0;
                if (nullRate > analyticsProperties.getQualityNullRateThreshold()) {
                    warnings.add("维度「" + dim + "」空值率 "
                            + String.format("%.0f%%", nullRate * 100) + "，分组可能失真");
                }
                if (distinct > 0 && distinct < analyticsProperties.getQualityMinDistinct()) {
                    warnings.add("维度「" + dim + "」样本 distinct 仅 " + distinct);
                }
            }
        }
        return new QualityAssessment(!warnings.isEmpty(), warnings);
    }

    public record QualityAssessment(boolean risky, List<String> warnings) {
        public AnalyticsDegradeCode code() {
            return risky ? AnalyticsDegradeCode.DATA_QUALITY : AnalyticsDegradeCode.NONE;
        }

        public String userMessage() {
            if (!risky) {
                return null;
            }
            return "数据质量存在风险（" + String.join("；", warnings) + "），结论仅供参考。";
        }
    }
}