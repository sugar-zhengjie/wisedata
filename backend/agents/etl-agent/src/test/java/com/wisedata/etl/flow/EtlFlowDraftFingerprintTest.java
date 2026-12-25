package com.wisedata.etl.flow;

import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;
import com.wisedata.etl.flow.dto.EtlFlowDraftSpec;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EtlFlowDraftFingerprintTest {

    @Test
    void sameCanonicalInputsSameFingerprint() {
        WarehouseBuildPlan plan = WarehouseBuildPlan.builder()
                .action("PARTIAL")
                .startDatasetId(7L)
                .buildLayers(List.of("DWD", "DWS"))
                .confidence(0.8)
                .build();
        EtlFlowDraftSpec ask = EtlFlowDraftSpec.builder()
                .userMessage("按 visit_name 汇总")
                .plan(plan)
                .build();
        EtlFlowDraftSpec etl = EtlFlowDraftSpec.builder()
                .userMessage("按 visit_name 汇总")
                .plan(plan)
                .datasetIds(List.of(7L))
                .build();
        List<Long> dsAsk = List.of(7L);
        List<Long> dsEtl = List.of(7L);
        assertThat(EtlFlowDraftFingerprint.of(ask, dsAsk))
                .isEqualTo(EtlFlowDraftFingerprint.of(etl, dsEtl));
    }

    @Test
    void differentPlanDifferentFingerprint() {
        var a = EtlFlowDraftSpec.builder().userMessage("x").plan(
                WarehouseBuildPlan.builder().action("FULL").build()).build();
        var b = EtlFlowDraftSpec.builder().userMessage("x").plan(
                WarehouseBuildPlan.builder().action("REUSE").build()).build();
        assertThat(EtlFlowDraftFingerprint.of(a, List.of()))
                .isNotEqualTo(EtlFlowDraftFingerprint.of(b, List.of()));
    }
}