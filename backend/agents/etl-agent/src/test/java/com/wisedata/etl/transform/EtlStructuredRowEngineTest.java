package com.wisedata.etl.transform;

import com.wisedata.core.datasource.model.ColumnSchema;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EtlStructuredRowEngineTest {

    @Test
    void selectAndFilter() {
        var cols = List.of(col("a"), col("b"), col("c"));
        var rows = List.of(
                Map.<String, Object>of("a", "1", "b", "x", "c", 10),
                Map.<String, Object>of("a", "2", "b", "y", "c", 3));
        var batch = new EtlStructuredRowEngine.RowBatch(cols, rows);
        var selected = EtlStructuredRowEngine.selectColumns(batch, List.of("a", "c"), false);
        assertEquals(2, selected.columns().size());
        var filtered = EtlStructuredRowEngine.filterRows(
                selected,
                "ALL",
                List.of(new EtlStructuredRowEngine.Condition("c", ">", "5")));
        assertEquals(1, filtered.rows().size());
    }

    private static ColumnSchema col(String name) {
        return ColumnSchema.builder().name(name).type("STRING").nullable(true).build();
    }
}