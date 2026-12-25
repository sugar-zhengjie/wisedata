package com.wisedata.server.warehouse;

import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.workflow.WorkflowRunCoordinator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class WorkflowRoundFocusService {

    private final HarnessSessionService harnessSessionService;
    private final WorkflowRunCoordinator workflowRunCoordinator;
    private final WorkflowStepSyncService workflowStepSyncService;

    public void focus(String sessionKey, int userTurnIndex, String question) {
        if (!StringUtils.hasText(sessionKey) || !StringUtils.hasText(question)) {
            return;
        }
        workflowRunCoordinator.focusUserTurn(sessionKey, userTurnIndex, question.trim());
        workflowStepSyncService.syncFromFlow(sessionKey);
    }
}