package com.wisedata.server.controller;

import com.wisedata.common.web.R;
import com.wisedata.core.entity.*;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.semantic.DimModelingService;
import com.wisedata.core.semantic.MetricCatalogService;
import com.wisedata.core.semantic.MetricMaterializePlanner;
import com.wisedata.core.semantic.MetricSqlPreviewService;
import com.wisedata.core.semantic.SemanticDiscoveryService;
import com.wisedata.core.semantic.SemanticService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/semantic")
@RequiredArgsConstructor
public class SemanticController {

    private final SemanticService semanticService;
    private final SemanticDiscoveryService discoveryService;
    private final MetricSqlPreviewService sqlPreviewService;
    private final MetricMaterializePlanner materializePlanner;
    private final MetricCatalogService metricCatalogService;
    private final DimModelingService dimModelingService;

    @GetMapping("/metrics")
    public R<List<SemMetric>> metrics(@RequestParam(required = false) String status) {
        return R.ok(semanticService.listMetrics(status));
    }

    @PostMapping("/metrics")
    public R<SemMetric> saveMetric(@RequestBody SemMetric metric) {
        return R.ok(semanticService.saveMetricDraft(metric));
    }

    @DeleteMapping("/metrics/{id}")
    public R<Void> deleteMetric(@PathVariable Long id) {
        semanticService.deleteMetric(id);
        return R.ok();
    }

    @PostMapping("/metrics/{id}/submit")
    public R<?> submitMetric(@PathVariable Long id, @RequestParam(defaultValue = "ui") String submittedBy) {
        return R.ok(semanticService.submitForApproval("sem_metric", id, submittedBy));
    }

    @GetMapping("/metrics/published")
    public R<List<SemMetric>> published() {
        return R.ok(semanticService.listPublishedMetrics());
    }

    @GetMapping("/metrics/{code}/detail")
    public R<java.util.Map<String, Object>> metricDetail(@PathVariable String code) {
        return R.ok(metricCatalogService.detail(code));
    }

    @PostMapping("/metrics/{code}/sql-preview")
    public R<?> sqlPreview(@PathVariable String code, @RequestBody(required = false) AnalyticsQuery query) {
        return R.ok(sqlPreviewService.preview(code, query));
    }

    @PostMapping("/metrics/materialize-plan")
    public R<java.util.Map<String, Object>> materializePlan(@RequestBody java.util.Map<String, Object> body) {
        String tableCode = body.get("tableCode") == null ? null : String.valueOf(body.get("tableCode"));
        @SuppressWarnings("unchecked")
        java.util.List<String> dimensions = body.get("dimensionColumns") instanceof java.util.List<?> list
                ? (java.util.List<String>) list
                : java.util.List.of();
        @SuppressWarnings("unchecked")
        java.util.List<String> metrics = body.get("metricColumns") instanceof java.util.List<?> list
                ? (java.util.List<String>) list
                : java.util.List.of();
        return R.ok(materializePlanner.plan(tableCode, dimensions, metrics));
    }

    @PostMapping("/dim-model/reverse/{datasetId}")
    public R<java.util.Map<String, Object>> reverseDimModel(@PathVariable Long datasetId,
                                                             @RequestParam(defaultValue = "ui") String triggeredBy) {
        return R.ok(dimModelingService.reverseDraftFromDwd(datasetId, triggeredBy));
    }

    @GetMapping("/dim-model/facts")
    public R<List<com.wisedata.core.entity.SemFact>> listFacts() {
        return R.ok(dimModelingService.listFacts());
    }

    @GetMapping("/dimensions")
    public R<List<SemDimension>> dimensions(@RequestParam(required = false) String status) {
        return R.ok(semanticService.listDimensions(status));
    }

    @PostMapping("/dimensions")
    public R<SemDimension> saveDimension(@RequestBody SemDimension dimension) {
        return R.ok(semanticService.saveDimensionDraft(dimension));
    }

    @DeleteMapping("/dimensions/{id}")
    public R<Void> deleteDimension(@PathVariable Long id) {
        semanticService.deleteDimension(id);
        return R.ok();
    }

    @PostMapping("/dimensions/{id}/submit")
    public R<?> submitDimension(@PathVariable Long id, @RequestParam(defaultValue = "ui") String submittedBy) {
        return R.ok(semanticService.submitForApproval("sem_dimension", id, submittedBy));
    }

    @GetMapping("/entities")
    public R<List<SemEntity>> entities(@RequestParam(required = false) String status) {
        return R.ok(semanticService.listEntities(status));
    }

    @PostMapping("/entities")
    public R<SemEntity> saveEntity(@RequestBody SemEntity entity) {
        return R.ok(semanticService.saveEntityDraft(entity));
    }

    @DeleteMapping("/entities/{id}")
    public R<Void> deleteEntity(@PathVariable Long id) {
        semanticService.deleteEntity(id);
        return R.ok();
    }

    @GetMapping("/bindings")
    public R<List<SemBinding>> bindings(@RequestParam(required = false) Long datasetId) {
        return R.ok(semanticService.listBindings(datasetId));
    }

    @PostMapping("/bindings")
    public R<SemBinding> saveBinding(@RequestBody SemBinding binding) {
        return R.ok(semanticService.saveBinding(binding));
    }

    @DeleteMapping("/bindings/{id}")
    public R<Void> deleteBinding(@PathVariable Long id) {
        semanticService.deleteBinding(id);
        return R.ok();
    }

    @PostMapping("/discover/dataset/{datasetId}")
    public R<SemDiscoverRun> discoverDataset(@PathVariable Long datasetId,
                                             @RequestParam(defaultValue = "ui") String triggeredBy) {
        return R.ok(discoveryService.discoverFromDataset(datasetId, triggeredBy));
    }

    @GetMapping("/discover/runs")
    public R<List<SemDiscoverRun>> discoverRuns(@RequestParam(defaultValue = "50") int limit) {
        return R.ok(discoveryService.listDiscoverRuns(limit));
    }
}