package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.ChartSpec;
import com.wisedata.core.config.HarnessProperties;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.datasource.model.QueryResult;
import com.wisedata.core.semantic.SemanticService;
import com.wisedata.core.volume.VolumeIngestService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AnalyticsQueryService {

    private final DatasetService datasetService;
    private final SemanticService semanticService;
    private final VolumeIngestService volumeIngestService;
    private final HarnessProperties harnessProperties;

    public QueryResult previewDataset(Long datasetId, int limit) {
        int capped = Math.min(limit, harnessProperties.getAnalyticsRowLimit());
        return datasetService.previewDataset(datasetId, capped);
    }

    public ChartSpec buildChartFromQuery(QueryResult result, String title) {
        List<Map<String, Object>> rows = result.getRows() != null ? result.getRows() : List.of();
        List<String> columns = result.getColumns() != null
                ? result.getColumns().stream().map(c -> c.getName()).toList()
                : List.of();
        String x = columns.isEmpty() ? "x" : columns.getFirst();
        String y = columns.size() > 1 ? columns.get(1) : x;
        for (String col : columns) {
            if (!col.equals(x) && columnLooksNumeric(rows, col)) {
                y = col;
                break;
            }
        }
        String chartType = inferChartType(rows, x, y);
        return ChartSpec.builder()
                .chartType(chartType)
                .title(title != null ? title : "查询结果")
                .xField(List.of(x))
                .yField(List.of(y))
                .data(rows)
                .build();
    }

    private boolean columnLooksNumeric(List<Map<String, Object>> rows, String col) {
        for (Map<String, Object> row : rows) {
            Object v = row.get(col);
            if (v instanceof Number) {
                return true;
            }
            if (v instanceof String s && !s.isBlank()) {
                try {
                    Double.parseDouble(s.trim());
                    return true;
                } catch (NumberFormatException ignored) {
                    return false;
                }
            }
        }
        return false;
    }

    private String inferChartType(List<Map<String, Object>> rows, String xField, String yField) {
        if (rows.isEmpty()) {
            return "table";
        }
        long distinctX = rows.stream().map(r -> String.valueOf(r.get(xField))).distinct().count();
        if (distinctX <= 12 && columnLooksNumeric(rows, yField)) {
            return "bar";
        }
        if (xField.toLowerCase().contains("date") || xField.toLowerCase().contains("day")) {
            return "line";
        }
        return distinctX > 20 ? "table" : "line";
    }

    public List<?> searchPublishedMetrics(String q) {
        return semanticService.listPublishedMetrics().stream()
                .filter(m -> q == null || q.isBlank()
                        || m.getName().contains(q) || m.getCode().contains(q))
                .toList();
    }

    public List<?> searchVolumeArtifacts(Long volumeId, String q) {
        return volumeIngestService.searchArtifacts(volumeId, q, 20);
    }
}