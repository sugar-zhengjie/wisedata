package com.wisedata.core.dataset;

import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.datasource.model.ColumnSchema;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class DatasetSyncWorker {

    private final DatasetService datasetService;

    @Async("datasetSyncExecutor")
    public void runFullSync(long syncLogId, ProjectContext projectContext) {
        if (projectContext != null) {
            ProjectContextHolder.set(projectContext);
        }
        try {
            datasetService.completeFullSync(syncLogId);
        } catch (Exception e) {
            log.error("dataset full sync failed, syncLogId={}", syncLogId, e);
        } finally {
            ProjectContextHolder.clear();
        }
    }

    @Async("datasetSyncExecutor")
    public void runTabularImport(long syncLogId, ProjectContext projectContext, Long datasetId, String tableName,
                                 List<ColumnSchema> columns, List<Map<String, Object>> rows) {
        if (projectContext != null) {
            ProjectContextHolder.set(projectContext);
        }
        try {
            datasetService.completeTabularImport(syncLogId, datasetId, tableName, columns, rows);
        } catch (Exception e) {
            log.error("tabular import failed, syncLogId={}", syncLogId, e);
        } finally {
            ProjectContextHolder.clear();
        }
    }
}