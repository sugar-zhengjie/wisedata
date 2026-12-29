package com.wisedata.core.warehouse;

import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;

import java.util.LinkedHashMap;
import java.util.Map;

/** 数仓规划 DTO 与 JSON/Graph checkpoint 之间的 ID 类型归一（避免 Integer/Long 混用导致 Jackson 失败）。 */
public final class WarehouseBuildPlanMaps {

    private WarehouseBuildPlanMaps() {
    }

    public static Map<String, Long> longKeyDatasetIds(Map<?, ?> raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        Map<String, Long> out = new LinkedHashMap<>();
        raw.forEach((k, v) -> {
            if (k != null && v instanceof Number n) {
                out.put(k.toString(), n.longValue());
            }
        });
        return out.isEmpty() ? null : out;
    }

    public static void normalizeDatasetIds(WarehouseBuildPlan plan) {
        if (plan == null) {
            return;
        }
        plan.setReuseDatasetByLayer(longKeyDatasetIds(plan.getReuseDatasetByLayer()));
    }

}