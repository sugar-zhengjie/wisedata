package com.wisedata.core.analytics;

import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.datasource.JdbcDataSourceConnector;
import com.wisedata.core.datasource.model.QueryResult;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.entity.DsDatasetColumn;
import com.wisedata.core.warehouse.WarehouseDatasetService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
@RequiredArgsConstructor
public class DatasetProfileService {

    private final AnalyticsQueryService analyticsQueryService;
    private final DatasetService datasetService;
    private final WarehouseDatasetService warehouseDatasetService;
    private final ReadOnlySqlExecutor readOnlySqlExecutor;

    public Map<String, Object> describe(Long datasetId, int sampleLimit) {
        QueryResult sample = analyticsQueryService.previewDataset(datasetId, sampleLimit);
        List<DsDatasetColumn> meta = datasetService.listColumns(datasetId);
        List<Map<String, Object>> rows = sample.getRows() != null ? sample.getRows() : List.of();
        List<String> names = sample.getColumns() != null
                ? sample.getColumns().stream().map(c -> c.getName()).toList()
                : List.of();

        List<Map<String, Object>> columns = new ArrayList<>();
        for (String col : names) {
            int nulls = 0;
            Set<Object> distinct = new HashSet<>();
            Double min = null;
            Double max = null;
            for (Map<String, Object> row : rows) {
                Object v = row.get(col);
                if (v == null || (v instanceof String s && s.isBlank())) {
                    nulls++;
                    continue;
                }
                distinct.add(v);
                Double num = toNumber(v);
                if (num != null) {
                    min = min == null ? num : Math.min(min, num);
                    max = max == null ? num : Math.max(max, num);
                }
            }
            Map<String, Object> stat = new LinkedHashMap<>();
            stat.put("column", col);
            stat.put("nullCount", nulls);
            stat.put("nullRate", rows.isEmpty() ? 0 : (double) nulls / rows.size());
            stat.put("distinctInSample", distinct.size());
            if (min != null) {
                stat.put("min", min);
                stat.put("max", max);
            }
            meta.stream().filter(c -> col.equals(c.getColumnName())).findFirst()
                    .ifPresent(c -> stat.put("type", c.getColumnType()));
            columns.add(stat);
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("datasetId", datasetId);
        summary.put("sampleRows", rows.size());
        summary.put("columnCount", names.size());
        summary.put("columns", columns);
        return summary;
    }

    public Map<String, Object> pivot(Long datasetId, String dimensionField, String measureField,
                                     int sampleLimit) {
        if (dimensionField == null || dimensionField.isBlank()) {
            throw new com.wisedata.common.exception.BizException("dimensionField required");
        }
        DsDataset dataset = datasetService.getById(datasetId);
        String dialect = warehouseDatasetService.warehouse().getDialect();
        String table = JdbcDataSourceConnector.quoteStatic(datasetService.resolveWarehouseTable(dataset), dialect);
        String sql = AnalyticsSqlCompiler.pivotSql(dialect, table, dimensionField, measureField);
        QueryResult result = readOnlySqlExecutor.execute(sql, sampleLimit);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("datasetId", datasetId);
        out.put("dimensionField", dimensionField);
        out.put("measureField", measureField);
        out.put("sql", sql);
        out.put("rows", result.getRows() == null ? List.of() : result.getRows());
        return out;
    }

    private Double toNumber(Object v) {
        if (v instanceof Number n) {
            return n.doubleValue();
        }
        if (v instanceof String s) {
            try {
                return Double.parseDouble(s.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}