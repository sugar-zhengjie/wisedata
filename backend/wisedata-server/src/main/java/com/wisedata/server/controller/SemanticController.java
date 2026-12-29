package com.wisedata.server.controller;

import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.R;
import com.wisedata.core.entity.*;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.semantic.DimModelingService;
import com.wisedata.core.semantic.MetricCatalogService;
import com.wisedata.core.semantic.MetricMaterializePlanner;
import com.wisedata.core.semantic.MetricSqlPreviewService;
import com.wisedata.core.semantic.SemanticDeriveService;
import com.wisedata.core.semantic.SemanticDiscoveryService;
import com.wisedata.core.semantic.dto.DeriveDimensionFromMetricRequest;
import com.wisedata.core.semantic.dto.DeriveMetricFromDimensionRequest;
import com.wisedata.core.semantic.dto.SemanticDeriveResult;
import com.wisedata.core.config.GovernanceProperties;
import com.wisedata.core.governance.MetricPublishApprovalService;
import com.wisedata.core.semantic.SemanticService;
import com.wisedata.core.semantic.osi.DerivedDatasetService;
import com.wisedata.core.semantic.osi.SemanticModelAssembler;
import com.wisedata.core.semantic.osi.SemanticModelGraphService;
import com.wisedata.core.semantic.osi.SemanticMetricQueryService;
import com.wisedata.core.semantic.osi.MaterializationVerifyService;
import com.wisedata.core.semantic.osi.ReportSemanticBootstrapService;
import com.wisedata.core.semantic.osi.AttributionEngine;
import com.wisedata.core.semantic.osi.SemanticGovernanceService;
import com.wisedata.core.semantic.osi.EtlSemanticExtractor;
import com.wisedata.core.semantic.osi.SemanticModelValidateService;
import com.wisedata.core.entity.SemDerivedDataset;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/semantic")
@RequiredArgsConstructor
public class SemanticController {

    private final SemanticService semanticService;
    private final SemanticDiscoveryService discoveryService;
    private final SemanticDeriveService semanticDeriveService;
    private final MetricSqlPreviewService sqlPreviewService;
    private final MetricMaterializePlanner materializePlanner;
    private final MetricCatalogService metricCatalogService;
    private final DimModelingService dimModelingService;
    private final GovernanceProperties governanceProperties;
    private final MetricPublishApprovalService metricPublishApprovalService;
    private final DerivedDatasetService derivedDatasetService;
    private final SemanticModelValidateService semanticModelValidateService;
    private final SemanticModelAssembler semanticModelAssembler;
    private final SemanticModelGraphService semanticModelGraphService;
    private final SemanticMetricQueryService semanticMetricQueryService;
    private final MaterializationVerifyService materializationVerifyService;
    private final ReportSemanticBootstrapService reportSemanticBootstrapService;
    private final AttributionEngine attributionEngine;
    private final SemanticGovernanceService semanticGovernanceService;
    private final EtlSemanticExtractor etlSemanticExtractor;

    /** 指标发布是否须走审批（对应配置 wisedata.governance.metric-publish-approval） */
    @GetMapping("/governance/settings")
    public R<Map<String, Object>> governanceSettings() {
        return R.ok(Map.of("metricPublishApproval", governanceProperties.isMetricPublishApproval()));
    }

    @GetMapping("/metrics")
    public R<?> metrics(@RequestParam(required = false) String status,
                        @RequestParam(required = false) String metricType,
                        @RequestParam(required = false) String keyword,
                        @RequestParam(required = false) Long page,
                        @RequestParam(required = false) Long size) {
        if (page != null || size != null) {
            return R.ok(semanticService.pageMetrics(status, metricType, keyword, PageQuery.of(page, size)));
        }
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

    /**
     * 发布指标：未开启审批时直接发布；开启时创建治理审批单（与前端「申请发布」一致）。
     */
    @PostMapping("/metrics/{id}/publish")
    public R<Map<String, Object>> publishMetric(@PathVariable Long id,
                                                @RequestParam(defaultValue = "ui") String submittedBy) {
        boolean approvalEnabled = governanceProperties.isMetricPublishApproval();
        Object outcome = metricPublishApprovalService.publishOrSubmit(id, submittedBy);
        if (outcome instanceof GovApproval approval) {
            return R.ok(Map.of(
                    "metricPublishApproval", true,
                    "mode", "APPROVAL",
                    "approval", approval));
        }
        return R.ok(Map.of(
                "metricPublishApproval", approvalEnabled,
                "mode", "DIRECT",
                "metric", outcome));
    }

    @GetMapping("/metrics/published")
    public R<List<SemMetric>> published() {
        return R.ok(semanticService.listPublishedMetrics());
    }

    @GetMapping("/metrics/{code}/detail")
    public R<java.util.Map<String, Object>> metricDetail(@PathVariable String code) {
        return R.ok(metricCatalogService.detail(code));
    }

    @GetMapping("/metrics/{code}/logic")
    public R<Map<String, Object>> metricLogic(@PathVariable String code) {
        Map<String, Object> logic = semanticModelAssembler.metricLogicBundle(code);
        if (logic.isEmpty()) {
            return R.fail("指标不存在");
        }
        logic.put("catalog", metricCatalogService.detail(code));
        return R.ok(logic);
    }

    @GetMapping("/derived-datasets")
    public R<?> derivedDatasets(@RequestParam(required = false) String status,
                                @RequestParam(required = false) String keyword,
                                @RequestParam(required = false) Long page,
                                @RequestParam(required = false) Long size) {
        if (page != null || size != null) {
            return R.ok(derivedDatasetService.page(status, keyword, PageQuery.of(page, size)));
        }
        return R.ok(derivedDatasetService.page(status, keyword, PageQuery.of(1L, 200L)).getRecords());
    }

    @PostMapping("/derived-datasets")
    public R<SemDerivedDataset> saveDerivedDataset(@RequestBody SemDerivedDataset body) {
        return R.ok(derivedDatasetService.saveDraft(body));
    }

    @PostMapping("/derived-datasets/{id}/publish")
    public R<SemDerivedDataset> publishDerivedDataset(@PathVariable Long id) {
        return R.ok(derivedDatasetService.publish(id));
    }

    @DeleteMapping("/derived-datasets/{id}")
    public R<Void> deleteDerivedDataset(@PathVariable Long id) {
        derivedDatasetService.delete(id);
        return R.ok();
    }

    @PostMapping("/model/validate")
    public R<Map<String, Object>> validateModel(@RequestBody Map<String, String> body) {
        String scope = body.getOrDefault("scope", "all");
        String ref = body.get("ref");
        return R.ok(semanticModelValidateService.validate(scope, ref));
    }

    @GetMapping("/model/graph")
    public R<Map<String, Object>> modelGraph() {
        return R.ok(semanticModelGraphService.modelGraph());
    }

    @PostMapping("/model/verify")
    public R<Map<String, Object>> verifyMaterialization(@RequestBody Map<String, String> body) {
        return R.ok(materializationVerifyService.verify(body.get("derivedDatasetCode"), body.get("mode")));
    }

    @PostMapping("/bootstrap/dataset/{datasetId}")
    public R<Map<String, Object>> bootstrapDataset(@PathVariable Long datasetId,
                                                   @RequestParam(defaultValue = "ui") String triggeredBy) {
        return R.ok(reportSemanticBootstrapService.bootstrapFromDataset(datasetId, triggeredBy));
    }

    @PostMapping("/attribution/metrics")
    public R<Map<String, Object>> attributeMetrics(@RequestBody Map<String, String> body) {
        return R.ok(attributionEngine.attributeMetrics(
                body.get("metricCode"),
                body.get("baselineStart"),
                body.get("currentStart"),
                body.get("timeColumn")));
    }

    @PostMapping("/attribution/dimensions")
    public R<Map<String, Object>> attributeDimensions(@RequestBody Map<String, Object> body) {
        @SuppressWarnings("unchecked")
        List<String> dimensions = body.get("dimensions") instanceof List<?> list
                ? (List<String>) list
                : List.of();
        return R.ok(attributionEngine.attributeDimensions(
                String.valueOf(body.get("metricCode")),
                dimensions,
                body.get("baselineStart") == null ? null : String.valueOf(body.get("baselineStart")),
                body.get("currentStart") == null ? null : String.valueOf(body.get("currentStart")),
                body.get("timeColumn") == null ? null : String.valueOf(body.get("timeColumn"))));
    }

    @GetMapping("/governance/duplicate-metrics")
    public R<List<Map<String, Object>>> duplicateMetrics() {
        return R.ok(semanticGovernanceService.findDuplicateMetrics());
    }

    @GetMapping("/etl/propose/{flowId}")
    public R<Map<String, Object>> proposeEtlSemantic(@PathVariable Long flowId) {
        return R.ok(etlSemanticExtractor.proposeFromFlow(flowId));
    }

    @PostMapping("/metrics/query")
    public R<Map<String, Object>> queryMetrics(@RequestBody Map<String, Object> body) {
        @SuppressWarnings("unchecked")
        java.util.List<String> metrics = body.get("metrics") instanceof java.util.List<?> list
                ? (java.util.List<String>) list
                : java.util.List.of();
        AnalyticsQuery template = new AnalyticsQuery();
        if (body.get("dimensions") instanceof java.util.List<?> dims) {
            template.setDimensions((java.util.List<String>) dims);
        }
        if (body.get("materializationMode") != null) {
            template.setMaterializationMode(String.valueOf(body.get("materializationMode")));
        }
        if (body.get("derivedDatasetCode") != null) {
            template.setDerivedDatasetCode(String.valueOf(body.get("derivedDatasetCode")));
        }
        boolean dryRun = Boolean.TRUE.equals(body.get("dryRun"));
        return R.ok(semanticMetricQueryService.query(metrics, template, dryRun));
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
    public R<?> dimensions(@RequestParam(required = false) String status,
                           @RequestParam(required = false) String keyword,
                           @RequestParam(required = false) Long page,
                           @RequestParam(required = false) Long size) {
        if (page != null || size != null) {
            return R.ok(semanticService.pageDimensions(status, keyword, PageQuery.of(page, size)));
        }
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

    /** 保留原维度，派生一条指标草稿（可带标志列计数等模板）。 */
    @PostMapping("/dimensions/{id}/derive-metric")
    public R<SemanticDeriveResult> deriveMetricFromDimension(
            @PathVariable Long id,
            @RequestBody(required = false) DeriveMetricFromDimensionRequest body) {
        return R.ok(semanticDeriveService.deriveMetricFromDimension(id, body));
    }

    /** 保留原指标，派生一条维度草稿并复制物理绑定。 */
    @PostMapping("/metrics/{id}/derive-dimension")
    public R<SemanticDeriveResult> deriveDimensionFromMetric(
            @PathVariable Long id,
            @RequestBody(required = false) DeriveDimensionFromMetricRequest body) {
        return R.ok(semanticDeriveService.deriveDimensionFromMetric(id, body));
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