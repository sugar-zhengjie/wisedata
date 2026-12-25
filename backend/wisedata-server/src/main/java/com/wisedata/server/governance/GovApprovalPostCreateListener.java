package com.wisedata.server.governance;

import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.event.GovApprovalCreatedEvent;
import com.wisedata.core.entity.GovApproval;
import com.wisedata.core.entity.PlatformProject;
import com.wisedata.core.governance.GovApprovalSnapshotWriter;
import com.wisedata.core.mapper.GovApprovalMapper;
import com.wisedata.core.project.PlatformProjectService;
import com.wisedata.etl.flow.FlowService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
@RequiredArgsConstructor
public class GovApprovalPostCreateListener {

    private final GovApprovalMapper approvalMapper;
    private final GovApprovalSnapshotWriter snapshotWriter;
    private final PlatformProjectService platformProjectService;
    private final FlowService flowService;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onApprovalCreated(GovApprovalCreatedEvent event) {
        if (event.getProjectId() != null) {
            try {
                PlatformProject project = platformProjectService.requireById(event.getProjectId());
                ProjectContextHolder.set(new ProjectContext(project.getId(), project.getCode()));
            } catch (Exception ex) {
                log.warn("approval post-create: skip context projectId={}: {}", event.getProjectId(), ex.getMessage());
                return;
            }
        }
        try {
            GovApproval approval = approvalMapper.selectById(event.getApprovalId());
            if (approval == null) {
                return;
            }
            long t0 = System.nanoTime();
            snapshotWriter.captureSnapshot(approval);
            log.info("approval snapshot async approvalId={} durationSec={}",
                    event.getApprovalId(), (System.nanoTime() - t0) / 1_000_000_000.0);
            if ("etl_flow".equals(event.getTargetType()) && event.getTargetId() != null) {
                flowService.reconcileDuplicateEtlFlowApprovals(event.getTargetId());
            }
        } catch (Exception ex) {
            log.error("approval post-create failed approvalId={}: {}", event.getApprovalId(), ex.getMessage(), ex);
        } finally {
            ProjectContextHolder.clear();
        }
    }
}