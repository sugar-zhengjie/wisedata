package com.wisedata.core.warehouse;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WarehouseLayerIntentHelperTest {

    @Test
    void explicitAdsLayer() {
        var layers = WarehouseLayerIntentHelper.resolveTargetLayers("在 ADS 应用层做指标看板");
        assertThat(layers).contains("ADS");
    }

    @Test
    void aggregationDefaultsToDws() {
        var layers = WarehouseLayerIntentHelper.resolveTargetLayers("按地区汇总销售额趋势");
        assertThat(layers).contains("DWS");
    }
}