package com.wisedata.core.warehouse;

import com.wisedata.common.enums.DatasetLayer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 从自然语言中推断问数/建仓所需数仓分层（可与默认策略合并）。
 */
public final class WarehouseLayerIntentHelper {

    private static final List<String> PIPELINE_ORDER = List.of(
            DatasetLayer.ODS.name(),
            DatasetLayer.DWD.name(),
            DatasetLayer.DIM.name(),
            DatasetLayer.DWS.name(),
            DatasetLayer.ADS.name());

    private WarehouseLayerIntentHelper() {
    }

    /**
     * 解析用户提到的分层；未提到时按问法给默认目标层（汇总→DWS，明细→DWD）。
     */
    public static List<String> resolveTargetLayers(String userMessage) {
        String q = userMessage != null ? userMessage.trim() : "";
        String lower = q.toLowerCase(Locale.ROOT);
        Set<String> explicit = new LinkedHashSet<>();
        if (mentions(lower, q, "ods", "贴源", "原始层", "源表")) {
            explicit.add(DatasetLayer.ODS.name());
        }
        if (mentions(lower, q, "dwd", "明细层", "清洗层", "明细宽表", "事实明细")) {
            explicit.add(DatasetLayer.DWD.name());
        }
        if (mentions(lower, q, "dim", "维度层", "维度表", "维表")) {
            explicit.add(DatasetLayer.DIM.name());
        }
        if (mentions(lower, q, "dws", "汇总层", "聚合层", "轻度汇总", "主题汇总")) {
            explicit.add(DatasetLayer.DWS.name());
        }
        if (mentions(lower, q, "ads", "应用层", "指标层", "报表层", "看板", "指标表", "应用数据")) {
            explicit.add(DatasetLayer.ADS.name());
        }
        if (!explicit.isEmpty()) {
            return expandPipelineThroughHighest(explicit);
        }
        if (mentions(lower, q, "汇总", "聚合", "趋势", "同比", "环比", "group by", "分组统计", "Top", "排名")) {
            return expandPipelineThroughHighest(Set.of(DatasetLayer.DWS.name()));
        }
        if (mentions(lower, q, "指标", "口径", "kpi")) {
            return expandPipelineThroughHighest(Set.of(DatasetLayer.ADS.name()));
        }
        return expandPipelineThroughHighest(Set.of(DatasetLayer.DWD.name()));
    }

    public static List<String> pipelineOrder() {
        return PIPELINE_ORDER;
    }

    /** 从 ODS 到集合中最高层的连续链路（用于建仓节点）。 */
    public static List<String> expandPipelineThroughHighest(Set<String> layers) {
        if (layers == null || layers.isEmpty()) {
            return List.of(DatasetLayer.DWD.name());
        }
        int maxIdx = -1;
        for (String layer : layers) {
            int idx = indexOfLayer(layer);
            if (idx > maxIdx) {
                maxIdx = idx;
            }
        }
        if (maxIdx < 0) {
            return List.of(DatasetLayer.DWD.name());
        }
        List<String> out = new ArrayList<>();
        for (int i = 0; i <= maxIdx; i++) {
            out.add(PIPELINE_ORDER.get(i));
        }
        return out;
    }

    public static int indexOfLayer(String layer) {
        if (layer == null) {
            return -1;
        }
        String n = layer.toUpperCase(Locale.ROOT);
        for (int i = 0; i < PIPELINE_ORDER.size(); i++) {
            if (PIPELINE_ORDER.get(i).equalsIgnoreCase(n)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean mentions(String lower, String raw, String... tokens) {
        for (String t : tokens) {
            if (t.length() <= 3) {
                if (lower.contains(t.toLowerCase(Locale.ROOT))) {
                    return true;
                }
            } else if (lower.contains(t.toLowerCase(Locale.ROOT)) || raw.contains(t)) {
                return true;
            }
        }
        return false;
    }
}