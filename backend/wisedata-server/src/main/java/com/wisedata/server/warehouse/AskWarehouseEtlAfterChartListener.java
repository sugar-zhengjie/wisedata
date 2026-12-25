package com.wisedata.server.warehouse;

import com.wisedata.common.event.BiReportSavedEvent;
import com.wisedata.core.config.AskReadyProperties;
import com.wisedata.harness.ask.AskWarehousePreferences;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.workflow.WorkflowRunCoordinator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Map;

/**
 * 问数图表落库后再触发 ODS→DWD 入仓，避免在 Analytics 执行前同步跑 ETL 导致 dispatch 失败、对话无结果。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AskWarehouseEtlAfterChartListener {

    private static final String QUERY_SLOT = "analyticsQuery";

    private final AskReadyProperties askReadyProperties;
    private final AskWarehouseEtlFollowUpService askWarehouseEtlFollowUpService;
    private final HarnessSessionService harnessSessionService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onBiReportSaved(BiReportSavedEvent event) {
        String sessionKey = event.getSessionKey();
        if (!askReadyProperties.isServerWarehousePipeline()) {
            return;
        }
        if (sessionKey == null || sessionKey.isBlank()) {
            return;
        }
        Map<String, Object> slots = harnessSessionService.getSlots(sessionKey);
        if (!AskWarehousePreferences.autoCreateWarehouse(slots)) {
            log.info("ask warehouse pipeline skipped (auto-create off) session={}", sessionKey);
            return;
        }
        if (askReadyProperties.isRequiresWarehouseFromPipelineOnly()
                && !Boolean.TRUE.equals(slots.get(WorkflowRunCoordinator.SLOT_ASK_REQUIRES_WAREHOUSE))) {
            log.info("ask warehouse pipeline skipped (pipeline requiresWarehouse=false) session={}", sessionKey);
            return;
        }
        String question = event.getQuestion();
        Long datasetId = datasetIdFromSlots(sessionKey);
        log.info("ask warehouse pipeline scheduled after chart session={} datasetId={}", sessionKey, datasetId);
        try {
            askWarehouseEtlFollowUpService.scheduleAfterAskExecuted(sessionKey, question, datasetId);
        } catch (Exception ex) {
            log.warn("ask warehouse pipeline schedule failed session={}: {}", sessionKey, ex.getMessage(), ex);
        }
    }

    private Long datasetIdFromSlots(String sessionKey) {
        try {
            Map<String, Object> slots = harnessSessionService.getSlots(sessionKey);
            Object raw = slots.get(QUERY_SLOT);
            if (!(raw instanceof Map<?, ?> query)) {
                return null;
            }
            Object id = query.get("datasetId");
            if (id instanceof Number n) {
                return n.longValue();
            }
        } catch (Exception ex) {
            log.debug("datasetId from slots skipped session={}: {}", sessionKey, ex.getMessage());
        }
        return null;
    }
}