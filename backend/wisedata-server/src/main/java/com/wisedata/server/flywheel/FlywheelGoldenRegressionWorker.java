package com.wisedata.server.flywheel;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.JobRunStatus;
import com.wisedata.core.analytics.FlywheelInsightService;
import com.wisedata.core.config.FlywheelProperties;
import com.wisedata.core.entity.FlywheelGoldenRun;
import com.wisedata.core.mapper.FlywheelGoldenRunMapper;
import com.wisedata.core.platform.PlatformJobService;
import com.wisedata.harness.eval.AnalyticsDslGoldenRunner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class FlywheelGoldenRegressionWorker {

    private final AnalyticsDslGoldenRunner dslGoldenRunner;
    private final PlatformJobService platformJobService;
    private final FlywheelGoldenRunMapper goldenRunMapper;
    private final FlywheelInsightService flywheelInsightService;
    private final FlywheelProperties flywheelProperties;
    private final ObjectMapper objectMapper;

    @Async("knowledgeDocExecutor")
    public void run(Long platformJobId, long projectId, Long approvalId, ProjectContext projectContext) {
        if (projectContext != null) {
            ProjectContextHolder.set(projectContext);
        }
        try {
            platformJobService.markRunning(platformJobId);
            Map<String, Object> result = dslGoldenRunner.run();
            int total = intVal(result.get("total"));
            int passed = intVal(result.get("passed"));
            double rate = total == 0 ? 1.0 : (double) passed / total;

            FlywheelGoldenRun row = new FlywheelGoldenRun();
            row.setProjectId(projectId);
            row.setApprovalId(approvalId);
            row.setPlatformJobId(platformJobId);
            row.setTotalCases(total);
            row.setPassedCases(passed);
            row.setPassRate(rate);
            try {
                row.setDetailJson(objectMapper.writeValueAsString(result));
            } catch (Exception ignored) {
            }
            row.setCreatedAt(LocalDateTime.now());
            goldenRunMapper.insert(row);

            if (rate < flywheelProperties.getGoldenPassRateThreshold()) {
                flywheelInsightService.recordGoldenFail(projectId, rate, approvalId, platformJobId);
            }
            platformJobService.markFinished(platformJobId, JobRunStatus.SUCCESS, null);
            log.info("flywheel golden regression done jobId={} pass={}/{} rate={}",
                    platformJobId, passed, total, rate);
        } catch (Exception ex) {
            platformJobService.markFinished(platformJobId, JobRunStatus.FAILED, ex.getMessage());
            log.warn("flywheel golden regression failed jobId={}: {}", platformJobId, ex.getMessage());
        } finally {
            ProjectContextHolder.clear();
        }
    }

    private static int intVal(Object o) {
        if (o instanceof Number n) {
            return n.intValue();
        }
        return 0;
    }
}