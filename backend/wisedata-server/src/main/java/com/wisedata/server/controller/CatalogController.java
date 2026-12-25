package com.wisedata.server.controller;

import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.common.web.R;
import com.wisedata.core.catalog.*;
import com.wisedata.core.catalog.dto.VolumeRequest;
import com.wisedata.core.entity.*;
import com.wisedata.core.volume.VolumeIngestService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/catalog")
@RequiredArgsConstructor
public class CatalogController {

    private final VolumeCatalogService volumeCatalogService;
    private final TableCatalogService tableCatalogService;
    private final ModelCatalogService modelCatalogService;
    private final ExternalCatalogService externalCatalogService;
    private final LineageService lineageService;
    private final VolumeIngestService volumeIngestService;

    @GetMapping("/volumes")
    public R<PageResult<CatVolume>> listVolumes(@RequestParam(defaultValue = "1") Long page,
                                                @RequestParam(defaultValue = "20") Long size) {
        return R.ok(volumeCatalogService.pageVolumes(PageQuery.of(page, size)));
    }

    @PostMapping("/volumes")
    public R<CatVolume> saveVolume(@RequestBody VolumeRequest request) {
        return R.ok(volumeCatalogService.save(request));
    }

    @PostMapping("/volumes/{id}/scan")
    public R<Map<String, Object>> scan(@PathVariable Long id) {
        int count = volumeCatalogService.scanVolumeObjects(id);
        return R.ok(Map.of("objectCount", count));
    }

    @GetMapping("/volumes/{id}/objects")
    public R<PageResult<CatVolumeObject>> objects(@PathVariable Long id,
                                                  @RequestParam(defaultValue = "1") Long page,
                                                  @RequestParam(defaultValue = "20") Long size) {
        return R.ok(volumeCatalogService.pageObjects(id, PageQuery.of(page, size)));
    }

    @PostMapping("/volumes/{id}/ingest")
    public R<IngestJob> ingest(@PathVariable Long id,
                               @RequestParam(required = false) String sessionId,
                               @RequestParam(defaultValue = "ui") String triggerBy) {
        return R.ok(volumeIngestService.submitIngest(id, sessionId, triggerBy));
    }

    @GetMapping("/ingest")
    public R<PageResult<IngestJob>> listIngest(@RequestParam(required = false) Long volumeId,
                                               @RequestParam(defaultValue = "1") Long page,
                                               @RequestParam(defaultValue = "20") Long size) {
        return R.ok(volumeIngestService.pageJobs(volumeId, PageQuery.of(page, size)));
    }

    @GetMapping("/ingest/{id}")
    public R<IngestJob> getIngest(@PathVariable Long id) {
        return R.ok(volumeIngestService.get(id));
    }

    @GetMapping("/tables")
    public R<PageResult<CatTableAsset>> tables(@RequestParam(defaultValue = "1") Long page,
                                               @RequestParam(defaultValue = "20") Long size) {
        return R.ok(tableCatalogService.page(PageQuery.of(page, size)));
    }

    @PostMapping("/tables")
    public R<CatTableAsset> saveTable(@RequestBody CatTableAsset asset) {
        return R.ok(tableCatalogService.save(asset));
    }

    @GetMapping("/models")
    public R<PageResult<CatModelAsset>> models(@RequestParam(defaultValue = "1") Long page,
                                              @RequestParam(defaultValue = "20") Long size) {
        return R.ok(modelCatalogService.page(PageQuery.of(page, size)));
    }

    @PostMapping("/models")
    public R<CatModelAsset> saveModel(@RequestBody CatModelAsset asset) {
        return R.ok(modelCatalogService.save(asset));
    }

    @PostMapping("/models/sync")
    public R<Map<String, Object>> syncModels() {
        return R.ok(Map.of("synced", modelCatalogService.syncPlaceholder()));
    }

    @GetMapping("/external")
    public R<PageResult<CatExternalMirror>> external(@RequestParam(defaultValue = "1") Long page,
                                                     @RequestParam(defaultValue = "20") Long size) {
        return R.ok(externalCatalogService.page(PageQuery.of(page, size)));
    }

    @PostMapping("/external")
    public R<CatExternalMirror> saveExternal(@RequestBody CatExternalMirror mirror) {
        return R.ok(externalCatalogService.save(mirror));
    }

    @PostMapping("/external/{id}/sync")
    public R<Map<String, Object>> syncExternal(@PathVariable Long id) {
        return R.ok(Map.of("synced", externalCatalogService.syncPlaceholder(id)));
    }

    @GetMapping("/lineage")
    public R<PageResult<CatLineageEdge>> lineage(@RequestParam(defaultValue = "1") Long page,
                                                 @RequestParam(defaultValue = "20") Long size) {
        return R.ok(lineageService.page(PageQuery.of(page, size)));
    }

    @PostMapping("/lineage")
    public R<CatLineageEdge> addLineage(@RequestParam String fromRef,
                                        @RequestParam String toRef,
                                        @RequestParam String edgeType) {
        return R.ok(lineageService.addEdge(fromRef, toRef, edgeType));
    }
}