package com.wisedata.core.knowledge;

import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.event.DatasetSchemaReindexEvent;
import com.wisedata.core.project.PlatformProjectService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
@RequiredArgsConstructor
public class DatasetSchemaReindexListener {

    private final SchemaVectorService schemaVectorService;
    private final PlatformProjectService platformProjectService;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onDatasetSchemaReindex(DatasetSchemaReindexEvent event) {
        if (event.getDatasetId() == null) {
            return;
        }
        if (event.getProjectId() != null) {
            try {
                var project = platformProjectService.requireById(event.getProjectId());
                ProjectContextHolder.set(new ProjectContext(project.getId(), project.getCode()));
            } catch (Exception ex) {
                log.warn("schema reindex skip: project {} unavailable: {}", event.getProjectId(), ex.getMessage());
                return;
            }
        }
        try {
            long t0 = System.nanoTime();
            schemaVectorService.reindexAfterSchemaChange(
                    event.getDatasetId(), event.getColumnsFingerprintBefore());
            log.info("schema reindex async datasetId={} durationSec={}",
                    event.getDatasetId(), (System.nanoTime() - t0) / 1_000_000_000.0);
        } catch (Exception ex) {
            log.warn("schema reindex async failed datasetId={}: {}", event.getDatasetId(), ex.getMessage());
        } finally {
            ProjectContextHolder.clear();
        }
    }
}