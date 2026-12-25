package com.wisedata.server.warehouse;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.event.BiReportSavedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
@RequiredArgsConstructor
public class HarnessBiDashboardEventListener {

    private final HarnessBiDashboardFollowUpService harnessBiDashboardFollowUpService;

    @Async("plannerResumeExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onBiReportSaved(BiReportSavedEvent event) {
        if (event.getSessionKey() == null || event.getSessionKey().isBlank()) {
            return;
        }
        var previous = ProjectContextHolder.get();
        if (event.getProjectContext() != null) {
            ProjectContextHolder.set(event.getProjectContext());
        }
        try {
            harnessBiDashboardFollowUpService.afterChartSaved(
                    event.getSessionKey(), event.getQuestion(), event.getReportId());
        } catch (Exception ex) {
            log.warn("harness dashboard listener failed session={}: {}", event.getSessionKey(), ex.getMessage(), ex);
        } finally {
            if (previous != null) {
                ProjectContextHolder.set(previous);
            } else {
                ProjectContextHolder.clear();
            }
        }
    }
}