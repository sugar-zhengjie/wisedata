package com.wisedata.server.flywheel;

import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.RunMode;
import com.wisedata.common.event.EtlFlowRunCompletedEvent;
import com.wisedata.core.config.FlywheelProperties;
import com.wisedata.core.governance.FlywheelGoldenRegressionTrigger;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Slf4j
@Component
@RequiredArgsConstructor
public class FlywheelEtlGoldenListener {

    private final FlywheelProperties properties;
    private final ObjectProvider<FlywheelGoldenRegressionTrigger> goldenTrigger;

    @EventListener
    public void onEtlCompleted(EtlFlowRunCompletedEvent event) {
        if (!properties.isGoldenAfterEtl()) {
            return;
        }
        if (!event.isSuccess() || event.getRunMode() != RunMode.FULL) {
            return;
        }
        if (!StringUtils.hasText(event.getSessionKey())) {
            return;
        }
        ProjectContext ctx = event.getProjectContext();
        if (ctx == null || ctx.projectId() == null) {
            return;
        }
        goldenTrigger.ifAvailable(t -> {
            ProjectContext previous = ProjectContextHolder.get();
            try {
                ProjectContextHolder.set(ctx);
                t.enqueueProjectEval(ctx.projectId(), "etl_flow", event.getFlowId(), "flywheel-after-etl");
            } finally {
                if (previous != null) {
                    ProjectContextHolder.set(previous);
                } else {
                    ProjectContextHolder.clear();
                }
            }
        });
    }
}