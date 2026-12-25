package com.wisedata.core.warehouse;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WarehouseLayerIntentHelperTest {

    @Test
    void cleaningIntentTargetsOdsDwdPipeline() {
        WarehouseAskIntent intent = WarehouseLayerIntentHelper.classifyIntent(
                "把 adverse_events ODS 清洗到 DWD，过滤不合理日期");
        assertThat(intent).isEqualTo(WarehouseAskIntent.CLEANING_TO_DWD);
        assertThat(WarehouseLayerIntentHelper.resolveTargetLayers("ods到dwd数据清洗"))
                .containsExactly("ODS", "DWD");
    }

    @Test
    void aggregateIntentTargetsDws() {
        WarehouseAskIntent intent = WarehouseLayerIntentHelper.classifyIntent("按治疗臂汇总 Top10 AE 发生率趋势");
        assertThat(intent).isEqualTo(WarehouseAskIntent.ANALYTICS_AGGREGATE);
        List<String> layers = WarehouseLayerIntentHelper.resolveTargetLayers("按臂分组统计汇总");
        assertThat(layers).contains("DWS");
    }

    @Test
    void detailAnalyticsDefaultsToDws() {
        assertThat(WarehouseLayerIntentHelper.classifyIntent("阳性受试者占比按 ECOG 分层"))
                .isEqualTo(WarehouseAskIntent.ANALYTICS_DETAIL);
        assertThat(WarehouseLayerIntentHelper.resolveTargetLayers("阳性受试者占比"))
                .containsExactly("ODS", "DWD", "DIM", "DWS");
    }
}