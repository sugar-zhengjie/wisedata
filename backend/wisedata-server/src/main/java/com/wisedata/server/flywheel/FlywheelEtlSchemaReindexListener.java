package com.wisedata.server.flywheel;

import com.wisedata.common.enums.RunMode;
import com.wisedata.common.event.DatasetSchemaReindexEvent;
import com.wisedata.common.event.EtlFlowRunCompletedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class FlywheelEtlSchemaReindexListener {

    private final ApplicationEventPublisher eventPublisher;

    @EventListener
    public void onEtlCompleted(EtlFlowRunCompletedEvent event) {
        if (!event.isSuccess() || event.getRunMode() != RunMode.FULL) {
            return;
        }
        Long datasetId = event.getOutputDatasetId();
        if (datasetId == null || event.getProjectContext() == null) {
            return;
        }
        Long projectId = event.getProjectContext().projectId();
        eventPublisher.publishEvent(new DatasetSchemaReindexEvent(this, datasetId, projectId, null));
    }
}