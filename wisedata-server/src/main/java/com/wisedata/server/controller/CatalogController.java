package com.wisedata.server.controller;

import com.wisedata.common.web.R;
import com.wisedata.core.catalog.*;
import com.wisedata.core.catalog.dto.VolumeRequest;
import com.wisedata.core.entity.*;
import com.wisedata.core.volume.VolumeIngestService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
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
    public R<List<CatVolume>> listVolumes() {
        return R.ok(volumeCatalogService.listVolumes());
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
    public R<List<CatVolumeObject>> objects(@PathVariable Long id) {
        return R.ok(volumeCatalogService.listObjects(id));
    }

    @PostMapping("/volumes/{id}/ingest")
    public R<IngestJob> ingest(@PathVariable Long id,
                               @RequestParam(required = false) String sessionId,
                               @RequestParam(defaultValue = "ui") String triggerBy) {
        return R.ok(volumeIngestService.submitIngest(id, sessionId, triggerBy));
    }

    @GetMapping("/ingest")
    public R<List<IngestJob>> listIngest(@RequestParam(required = false) Long volumeId) {
        return R.ok(volumeIngestService.listJobs(volumeId));
    }

    @GetMapping("/ingest/{id}")
    public R<IngestJob> getIngest(@PathVariable Long id) {
        return R.ok(volumeIngestService.get(id));
    }

    @GetMapping("/tables")
    public R<List<CatTableAsset>> tables() {
        return R.ok(tableCatalogService.list());
    }

    @PostMapping("/tables")
    public R<CatTableAsset> saveTable(@RequestBody CatTableAsset asset) {
        return R.ok(tableCatalogService.save(asset));
    }

    @GetMapping("/models")
    public R<List<CatModelAsset>> models() {
        return R.ok(modelCatalogService.list());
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
    public R<List<CatExternalMirror>> external() {
        return R.ok(externalCatalogService.list());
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
    public R<List<CatLineageEdge>> lineage() {
        return R.ok(lineageService.list());
    }

    @PostMapping("/lineage")
    public R<CatLineageEdge> addLineage(@RequestParam String fromRef,
                                        @RequestParam String toRef,
                                        @RequestParam String edgeType) {
        return R.ok(lineageService.addEdge(fromRef, toRef, edgeType));
    }
}