package com.wisedata.core.warehouse;

import com.wisedata.common.enums.DatasetLayer;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.warehouse.dto.WarehouseBuildPlan;

import java.util.ArrayList;
import java.util.List;

/**
 * 问数成功后 Harness Agent 链下发 {@code etl.materialize_draft} 前，与 {@code AskWarehouseEtlFollowUpService} 对齐的规划修正。
 */
public final class PostAskWarehousePlanSupport {

    private static final List<String> DEFAULT_BUILD_LAYERS = List.of("DWD", "DWS", "ADS");

    private PostAskWarehousePlanSupport() {
    }

    /**
     * @return {@code false} 表示分层已齐全、无需再生成建仓 DAG
     */
    public static boolean prepareForHarnessMaterialize(
            WarehouseBuildPlan plan,
            AnalyticsExecution execution,
            DsDataset queryDataset) {
        if (plan == null) {
            return false;
        }
        if (queryDataset != null) {
            applyQueryDataset(plan, queryDataset);
        }
        if (shouldSkipReuseWithAnalyticLayers(plan)) {
            return false;
        }
        promoteToPartialBuildIfNeeded(plan, execution);
        List<String> build = plan.getBuildLayers();
        return build != null && !build.isEmpty();
    }

    private static void applyQueryDataset(WarehouseBuildPlan plan, DsDataset ds) {
        plan.setStartDatasetId(ds.getId());
        plan.setStartLayer(ds.getLayer() != null ? ds.getLayer() : DatasetLayer.ODS.name());
        plan.setNeedClarify(false);
        if (!DatasetLayer.ODS.name().equalsIgnoreCase(ds.getLayer())) {
            return;
        }
        plan.setAction("PARTIAL");
        List<String> targets = plan.getTargetLayers() != null && !plan.getTargetLayers().isEmpty()
                ? plan.getTargetLayers()
                : DEFAULT_BUILD_LAYERS;
        List<String> toBuild = new ArrayList<>();
        for (String layer : targets) {
            if (!DatasetLayer.ODS.name().equalsIgnoreCase(layer)) {
                toBuild.add(layer);
            }
        }
        if (toBuild.isEmpty()) {
            toBuild = new ArrayList<>(DEFAULT_BUILD_LAYERS);
        }
        plan.setBuildLayers(toBuild);
        plan.setMissingLayers(new ArrayList<>(toBuild));
    }

    private static boolean shouldSkipReuseWithAnalyticLayers(WarehouseBuildPlan plan) {
        if (!"REUSE".equalsIgnoreCase(plan.getAction())) {
            return false;
        }
        List<String> build = plan.getBuildLayers();
        if (build != null && !build.isEmpty()) {
            return false;
        }
        build = plan.getMissingLayers();
        if (build != null && !build.isEmpty()) {
            return false;
        }
        String start = plan.getStartLayer();
        return start != null && !DatasetLayer.ODS.name().equalsIgnoreCase(start);
    }

    private static void promoteToPartialBuildIfNeeded(WarehouseBuildPlan plan, AnalyticsExecution execution) {
        if (plan.getBuildLayers() != null && !plan.getBuildLayers().isEmpty()) {
            plan.setAction("PARTIAL");
            plan.setNeedClarify(false);
            return;
        }
        if (plan.getMissingLayers() != null && !plan.getMissingLayers().isEmpty()) {
            plan.setBuildLayers(new ArrayList<>(plan.getMissingLayers()));
            plan.setAction("PARTIAL");
            plan.setNeedClarify(false);
            return;
        }
        boolean explore = execution != null && execution.getQuery() != null
                && execution.getQuery().isExploreQuery();
        boolean odsStart = DatasetLayer.ODS.name().equalsIgnoreCase(plan.getStartLayer());
        if (explore || odsStart) {
            plan.setAction("PARTIAL");
            plan.setNeedClarify(false);
            plan.setBuildLayers(new ArrayList<>(DEFAULT_BUILD_LAYERS));
            plan.setMissingLayers(new ArrayList<>(DEFAULT_BUILD_LAYERS));
        }
    }
}