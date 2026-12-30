package com.wisedata.harness.autonomy;

import com.wisedata.harness.ask.AskWarehousePreferences;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class HarnessAutonomyPolicyTest {

    @Test
    void explicitLevelOverridesAutoCreateFlag() {
        Map<String, Object> slots = Map.of(
                HarnessAutonomyPolicy.SLOT_AUTONOMY_LEVEL, AgentAutonomyLevel.L0_SUGGEST.name(),
                AskWarehousePreferences.SLOT_AUTO_CREATE_WAREHOUSE, true);
        assertThat(HarnessAutonomyPolicy.resolveFromSlots(slots)).isEqualTo(AgentAutonomyLevel.L0_SUGGEST);
        assertThat(AskWarehousePreferences.autoCreateWarehouse(slots)).isFalse();
    }

    @Test
    void legacyAutoCreateMapsToL2() {
        Map<String, Object> slots = Map.of(AskWarehousePreferences.SLOT_AUTO_CREATE_WAREHOUSE, true);
        assertThat(HarnessAutonomyPolicy.resolveFromSlots(slots)).isEqualTo(AgentAutonomyLevel.L2_AUTO_ETL_DRAFT);
        assertThat(AskWarehousePreferences.autoRunEtlJob(slots)).isFalse();
    }

    @Test
    void l3AllowsRunFull() {
        Map<String, Object> slots = Map.of(
                HarnessAutonomyPolicy.SLOT_AUTONOMY_LEVEL, AgentAutonomyLevel.L3_AUTO_ETL_RUN.name());
        assertThat(AskWarehousePreferences.autoCreateWarehouse(slots)).isTrue();
        assertThat(AskWarehousePreferences.autoRunEtlJob(slots)).isTrue();
    }
}