package com.wisedata.server.bi;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.enums.JobRunStatus;
import com.wisedata.common.enums.PlatformJobType;
import com.wisedata.core.analytics.AnalyticsExecutionContext;
import com.wisedata.core.analytics.AnalyticsSchedules;
import com.wisedata.core.analytics.BiReportStore;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.entity.BiDashboard;
import com.wisedata.core.entity.BiReport;
import com.wisedata.core.entity.PlatformProject;
import com.wisedata.core.mapper.BiDashboardMapper;
import com.wisedata.core.mapper.BiReportMapper;
import com.wisedata.core.mapper.PlatformProjectMapper;
import com.wisedata.core.platform.PlatformJobService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class BiRefreshScheduler {

    private final BiReportMapper reportMapper;
    private final BiDashboardMapper dashboardMapper;
    private final BiReportStore biReportStore;
    private final BiDashboardService biDashboardService;
    private final PlatformJobService platformJobService;
    private final PlatformProjectMapper projectMapper;
    private final AnalyticsExecutionContext analyticsExecutionContext;
    private final AnalyticsProperties analyticsProperties;

    @Scheduled(fixedDelay = 60_000)
    public void poll() {
        LocalDateTime now = LocalDateTime.now();
        List<BiReport> reports = reportMapper.selectList(new LambdaQueryWrapper<BiReport>()
                .isNotNull(BiReport::getCronExpr)
                .ne(BiReport::getCronExpr, "")
                .and(q -> q.isNull(BiReport::getNextRunAt).or().le(BiReport::getNextRunAt, now)));
        for (BiReport report : reports) {
            report.setNextRunAt(AnalyticsSchedules.nextRun(report.getCronExpr(), report.getTimezone()));
            reportMapper.updateById(report);
            refreshReport(report);
        }
        List<BiDashboard> dashboards = dashboardMapper.selectList(new LambdaQueryWrapper<BiDashboard>()
                .isNotNull(BiDashboard::getCronExpr)
                .ne(BiDashboard::getCronExpr, "")
                .and(q -> q.isNull(BiDashboard::getNextRunAt).or().le(BiDashboard::getNextRunAt, now)));
        for (BiDashboard dashboard : dashboards) {
            dashboard.setNextRunAt(AnalyticsSchedules.nextRun(dashboard.getCronExpr(), dashboard.getTimezone()));
            dashboardMapper.updateById(dashboard);
            refreshDashboard(dashboard);
        }
    }

    private void refreshReport(BiReport report) {
        var job = platformJobService.create(PlatformJobType.BI_REFRESH, "bi_report", report.getId(), null, "schedule",
                report.getProjectId());
        Long userId = report.getSavedUserId();
        String roleCode = report.getSavedRoleCode();
        boolean noSavedIdentity = userId == null && (roleCode == null || roleCode.isBlank());
        analyticsExecutionContext.runWithPrincipal(report.getProjectId(), userId, roleCode, () -> {
            platformJobService.markRunning(job.getId());
            try {
                AnalyticsExecution execution = biReportStore.refresh(report.getId(), true);
                if (!execution.isSuccess()) {
                    platformJobService.markFinished(job.getId(), JobRunStatus.FAILED,
                            execution.getMessage() == null ? "刷新失败" : execution.getMessage());
                    return;
                }
                String summary = noSavedIdentity
                        ? "报表已刷新（仅必加过滤，未应用行级策略）"
                        : "报表已刷新";
                platformJobService.markFinished(job.getId(), JobRunStatus.SUCCESS, summary);
            } catch (RuntimeException ex) {
                log.warn("scheduled report refresh failed id={}: {}", report.getId(), ex.getMessage());
                platformJobService.markFinished(job.getId(), JobRunStatus.FAILED, ex.getMessage());
            }
        });
    }

    private void refreshDashboard(BiDashboard dashboard) {
        var job = platformJobService.create(PlatformJobType.BI_REFRESH, "bi_dashboard", dashboard.getId(), null, "schedule");
        String roleCode = analyticsProperties.getScheduleDefaultRole();
        analyticsExecutionContext.runWithPrincipal(dashboard.getProjectId(), null, roleCode, () -> {
            platformJobService.markRunning(job.getId());
            try {
                biDashboardService.run(dashboard.getId(), null, true);
                platformJobService.markFinished(job.getId(), JobRunStatus.SUCCESS, "看板已刷新");
            } catch (RuntimeException ex) {
                log.warn("scheduled dashboard refresh failed id={}: {}", dashboard.getId(), ex.getMessage());
                platformJobService.markFinished(job.getId(), JobRunStatus.FAILED, ex.getMessage());
            }
        });
    }

    private void withProject(Long projectId, Runnable action) {
        PlatformProject project = projectId == null ? null : projectMapper.selectById(projectId);
        String code = project != null && project.getCode() != null ? project.getCode() : ProjectContextHolder.DEFAULT_PROJECT_CODE;
        ProjectContextHolder.set(new ProjectContext(projectId, code));
        try {
            action.run();
        } finally {
            ProjectContextHolder.clear();
        }
    }
}
