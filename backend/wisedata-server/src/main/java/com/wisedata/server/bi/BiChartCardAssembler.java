package com.wisedata.server.bi;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.core.analytics.AnalyticsDataSourceKindResolver;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AnalyticsProvenance;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.entity.BiReport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
@RequiredArgsConstructor
public class BiChartCardAssembler {

    private final ObjectMapper objectMapper;

    public void attachTrustFields(BiChartCard card, AnalyticsExecution execution, BiReport report) {
        if (card == null) {
            return;
        }
        if (execution != null) {
            card.setSql(execution.getSql());
            card.setCompareSql(execution.getCompareSql());
            card.setProvenance(execution.getProvenance());
            card.setDataSourceKind(execution.getDataSourceKind());
            if (execution.getDegradeCode() != null) {
                card.setDegradeCode(execution.getDegradeCode().name());
            }
            if (execution.getQuery() != null) {
                card.setQuery(execution.getQuery());
            }
            return;
        }
        if (report == null) {
            return;
        }
        card.setSql(report.getSqlText());
        card.setCompareSql(report.getCompareSqlText());
        card.setProvenance(readProvenance(report.getProvenanceJson()));
        AnalyticsQuery q = readQueryJson(report.getQueryJson());
        card.setDataSourceKind(AnalyticsDataSourceKindResolver.fromQuery(q));
    }

    private AnalyticsProvenance readProvenance(String json) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            return objectMapper.readValue(json, AnalyticsProvenance.class);
        } catch (Exception e) {
            return null;
        }
    }

    private AnalyticsQuery readQueryJson(String json) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            return objectMapper.readValue(json, AnalyticsQuery.class);
        } catch (Exception e) {
            return null;
        }
    }
}