package com.wisedata.server.etl;

import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.event.EtlFlowAutoApproveRequestedEvent;
import com.wisedata.core.entity.PlatformProject;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.core.entity.GovApproval;
import com.wisedata.core.governance.GovernanceService;
import com.wisedata.core.project.PlatformProjectService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
@RequiredArgsConstructor
public class EtlFlowAutoApproveListener {

    private final GovernanceService governanceService;
    private final PlatformProjectService platformProjectService;
    private final EtlFlowAutoRunService etlFlowAutoRunService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onFlowSubmitted(EtlFlowAutoApproveRequestedEvent event) {
        if (!platformProjectService.isEtlAutoApprove(event.getProjectId())) {
            return;
        }
        ProjectContext previous = ProjectContextHolder.get();
        PlatformProject project = platformProjectService.requireById(event.getProjectId());
        ProjectContextHolder.set(new ProjectContext(project.getId(), project.getCode()));
        try {
            if (event.getApprovalId() == null) {
                log.info("ETL skip governance (project auto-approve) flow={}", event.getFlowId());
                etlFlowAutoRunService.scheduleFullAfterAutoApprove(event);
                return;
            }
            GovApproval decided = governanceService.decideEtlFlowAuto(event.getApprovalId(), event.getSubmittedBy());
            log.info("ETL auto-approve done flow={} approvalId={} status={}",
                    event.getFlowId(), event.getApprovalId(), decided.getStatus());
            if (SemanticStatus.PUBLISHED.name().equals(decided.getStatus())) {
                etlFlowAutoRunService.scheduleFullAfterAutoApprove(event);
            } else {
                log.warn("ETL auto FULL skipped flow={} approvalId={} status={}",
                        event.getFlowId(), event.getApprovalId(), decided.getStatus());
            }
        } catch (Exception ex) {
            log.error("ETL auto-approve failed flow={} project={}: {}",
                    event.getFlowId(), project.getCode(), ex.getMessage(), ex);
        } finally {
            if (previous != null) {
                ProjectContextHolder.set(previous);
            } else {
                ProjectContextHolder.clear();
            }
        }
    }
}
