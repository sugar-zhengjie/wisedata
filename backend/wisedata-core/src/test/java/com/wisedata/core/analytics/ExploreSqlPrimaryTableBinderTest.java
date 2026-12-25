package com.wisedata.core.analytics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExploreSqlPrimaryTableBinderTest {

    @Test
    void rewritesWrongFromTableToResolvedWarehouseName() {
        String sql = "SELECT treatment_arm, COUNT(*) FROM imbrave150_simulated GROUP BY treatment_arm";
        String bound = ExploreSqlPrimaryTableBinder.bindPrimaryTable(sql, "test_ods_imbrave150_simulated");
        assertTrue(bound.contains("FROM test_ods_imbrave150_simulated"));
        assertTrue(!bound.contains("FROM imbrave150_simulated"));
    }

    @Test
    void leavesSqlUnchangedWhenWarehouseTableAlreadyPresent() {
        String sql = "SELECT 1 FROM test_ods_imbrave150_simulated LIMIT 10";
        assertEquals(sql, ExploreSqlPrimaryTableBinder.bindPrimaryTable(sql, "test_ods_imbrave150_simulated"));
    }

    @Test
    void rewritesQualifiedWrongTable() {
        String sql = "SELECT 1 FROM wise_data_dw.imbrave150_simulated";
        String bound = ExploreSqlPrimaryTableBinder.bindPrimaryTable(sql, "test_ods_imbrave150_simulated");
        assertEquals("SELECT 1 FROM test_ods_imbrave150_simulated", bound);
    }
}