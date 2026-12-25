package com.wisedata.server.flywheel;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.core.analytics.AnalyticsExecutionContext;
import com.wisedata.core.entity.PlatformProject;
import com.wisedata.core.governance.FlywheelGoldenRegressionTrigger;
import com.wisedata.core.mapper.PlatformProjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class FlywheelNightlyGoldenScheduler {

    private final PlatformProjectMapper projectMapper;
    private final AnalyticsExecutionContext analyticsExecutionContext;
    private final ObjectProvider<FlywheelGoldenRegressionTrigger> goldenTrigger;

    @Scheduled(cron = "${wisedata.flywheel.nightly-golden-cron:0 0 2 * * *}")
    public void nightly() {
        List<PlatformProject> projects = projectMapper.selectList(new LambdaQueryWrapper<PlatformProject>()
                .eq(PlatformProject::getEnabled, true));
        for (PlatformProject project : projects) {
            goldenTrigger.ifAvailable(t -> analyticsExecutionContext.runWithPrincipal(
                    project.getId(), null, "ADMIN", () -> {
                        t.enqueueProjectEval(project.getId(), "nightly", null, "flywheel-nightly");
                        return null;
                    }));
        }
    }
}