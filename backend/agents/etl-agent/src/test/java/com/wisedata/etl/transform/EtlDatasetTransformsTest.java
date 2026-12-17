package com.wisedata.etl.transform;

import com.wisedata.core.datasource.model.ColumnSchema;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EtlDatasetTransformsTest {

    @Test
    void pivotRowsToColumns() {
        List<ColumnSchema> cols = List.of(
                col("region"), col("month"), col("amount"));
        List<Map<String, Object>> rows = List.of(
                row("region", "华东", "month", "1月", "amount", 10),
                row("region", "华东", "month", "2月", "amount", 20),
                row("region", "华北", "month", "1月", "amount", 5));
        var out = EtlDatasetTransforms.pivotRowsToColumns(cols, rows, List.of("region"), "month", "amount", "SUM");
        assertEquals(2, out.rows().size());
        assertEquals(3, out.columns().size());
        assertEquals(10.0, toDouble(out.rows().getFirst().get("c_1月")));
    }

    @Test
    void unpivotColumnsToRows() {
        List<ColumnSchema> cols = List.of(col("id"), col("jan"), col("feb"));
        List<Map<String, Object>> rows = List.of(row("id", "A", "jan", 1, "feb", 2));
        var out = EtlDatasetTransforms.unpivotColumnsToRows(
                cols, rows, List.of("id"), List.of("jan", "feb"), "m", "v");
        assertEquals(2, out.rows().size());
        assertEquals("jan", out.rows().get(0).get("m"));
        assertEquals(1, out.rows().get(0).get("v"));
    }

    @Test
    void sortRowsDesc() {
        List<ColumnSchema> cols = List.of(col("n"));
        List<Map<String, Object>> rows = List.of(row("n", "2"), row("n", "10"), row("n", "1"));
        var out = EtlDatasetTransforms.sortRows(
                cols, rows, List.of(new EtlDatasetTransforms.SortKey("n", true)));
        assertEquals("2", out.rows().get(0).get("n"));
    }

    @Test
    void matrixTranspose() {
        List<ColumnSchema> cols = List.of(col("a"), col("b"));
        List<Map<String, Object>> rows = List.of(
                row("a", 1, "b", 2),
                row("a", 3, "b", 4));
        var out = EtlDatasetTransforms.matrixTranspose(cols, rows, null);
        assertEquals(2, out.rows().size());
        assertEquals(1, out.rows().get(0).get("row_1"));
        assertEquals(3, out.rows().get(0).get("row_2"));
    }

    private static ColumnSchema col(String name) {
        return ColumnSchema.builder().name(name).type("STRING").nullable(true).build();
    }

    private static Map<String, Object> row(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return m;
    }

    private static double toDouble(Object v) {
        return Double.parseDouble(String.valueOf(v));
    }
}