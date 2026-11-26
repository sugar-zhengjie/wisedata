package com.wisedata.core.analytics;

import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.datasource.model.ColumnSchema;
import com.wisedata.core.datasource.model.QueryResult;
import com.wisedata.core.entity.DsDatasetColumn;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DatasetProfileServiceTest {

    @Mock
    private AnalyticsQueryService analyticsQueryService;
    @Mock
    private DatasetService datasetService;
    @InjectMocks
    private DatasetProfileService service;

    @Test
    void pivotAggregatesByDimension() {
        QueryResult sample = QueryResult.builder()
                .columns(List.of(ColumnSchema.builder().name("region").build(),
                        ColumnSchema.builder().name("amount").build()))
                .rows(List.of(
                        Map.of("region", "A", "amount", 10),
                        Map.of("region", "A", "amount", 5),
                        Map.of("region", "B", "amount", 3)))
                .build();
        when(analyticsQueryService.previewDataset(1L, 500)).thenReturn(sample);
        var out = service.pivot(1L, "region", "amount", 500);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) out.get("rows");
        assertThat(rows).hasSize(2);
    }

    @Test
    void describeCountsNulls() {
        QueryResult sample = QueryResult.builder()
                .columns(List.of(ColumnSchema.builder().name("x").build()))
                .rows(List.of(Map.of("x", 1), Map.of()))
                .build();
        when(analyticsQueryService.previewDataset(2L, 200)).thenReturn(sample);
        when(datasetService.listColumns(2L)).thenReturn(List.of(new DsDatasetColumn()));
        var out = service.describe(2L, 200);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> cols = (List<Map<String, Object>>) out.get("columns");
        assertThat(cols.getFirst().get("nullCount")).isEqualTo(1);
    }
}