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
        List<Map<String, Object>> rows = result.getRows();
        List<String> columns = result.getColumns() != null
                ? result.getColumns().stream().map(c -> c.getName()).toList()
                : List.of();
        String x = columns.isEmpty() ? "x" : columns.getFirst();
        String y = columns.size() > 1 ? columns.get(1) : x;
        return ChartSpec.builder()
                .chartType("line")
                .title(title != null ? title : "查询结果")
                .xField(List.of(x))
                .yField(List.of(y))
                .data(rows)
                .build();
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