package com.wisedata.server.config;

import com.wisedata.core.semantic.SemanticDiscoveryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class DatasetSemanticDiscoverHook {

    private final SemanticDiscoveryService discoveryService;

    public void afterDatasetReady(Long datasetId, String triggeredBy) {
        try {
            discoveryService.discoverFromDataset(datasetId, triggeredBy);
        } catch (Exception e) {
            log.warn("semantic auto-discover skipped for dataset {}: {}", datasetId, e.getMessage());
        }
    }
}