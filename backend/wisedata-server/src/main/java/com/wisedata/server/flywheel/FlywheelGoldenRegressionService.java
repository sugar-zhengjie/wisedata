package com.wisedata.server.flywheel;

import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.PlatformJobType;
import com.wisedata.core.entity.GovApproval;
import com.wisedata.core.governance.FlywheelGoldenRegressionTrigger;
import com.wisedata.core.platform.PlatformJobService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class FlywheelGoldenRegressionService implements FlywheelGoldenRegressionTrigger {

    private final PlatformJobService platformJobService;
    private final FlywheelGoldenRegressionWorker worker;

    @Override
    public void enqueueAfterApprove(GovApproval approval, String decidedBy) {
        if (approval == null || approval.getProjectId() == null) {
            return;
        }
        String target = approval.getTargetType();
        if (!"sem_metric".equals(target) && !"etl_flow".equals(target)) {
            return;
        }
        ProjectContext ctx = ProjectContextHolder.get();
        var job = platformJobService.create(
                PlatformJobType.HARNESS_GOLDEN_EVAL,
                "gov_approval",
                approval.getId(),
                null,
                decidedBy != null ? decidedBy : "governance");
        worker.run(job.getId(), approval.getProjectId(), approval.getId(), ctx);
    }

    @Override
    public void enqueueProjectEval(long projectId, String refType, Long refId, String triggerBy) {
        ProjectContext ctx = ProjectContextHolder.get();
        var job = platformJobService.create(
                PlatformJobType.HARNESS_GOLDEN_EVAL,
                refType != null ? refType : "flywheel",
                refId,
                null,
                triggerBy != null ? triggerBy : "flywheel-auto",
                projectId);
        worker.run(job.getId(), projectId, null, ctx);
    }
}