package com.wisedata.server.controller;

import com.wisedata.common.auth.ProjectPermission;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.common.web.R;
import com.wisedata.core.analytics.FlywheelInsightService;
import com.wisedata.core.analytics.FlywheelSummaryService;
import com.wisedata.core.auth.ProjectAuthorizationService;
import com.wisedata.core.entity.AnalyticsAskEvent;
import com.wisedata.core.entity.FlywheelActionLog;
import com.wisedata.core.entity.FlywheelInsight;
import com.wisedata.core.mapper.FlywheelActionLogMapper;
import com.wisedata.core.persistence.MapperPage;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.config.FlywheelProperties;
import com.wisedata.server.flywheel.FlywheelActionApplyService;
import com.wisedata.server.flywheel.FlywheelPharmaGoldenImporter;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/analytics/flywheel")
@RequiredArgsConstructor
public class AnalyticsFlywheelController {

    private final FlywheelSummaryService summaryService;
    private final FlywheelInsightService insightService;
    private final ProjectAuthorizationService projectAuthorizationService;
    private final FlywheelActionApplyService actionApplyService;
    private final FlywheelActionLogMapper actionLogMapper;
    private final FlywheelProperties flywheelProperties;
    private final FlywheelPharmaGoldenImporter pharmaGoldenImporter;

    @GetMapping("/summary")
    public R<Map<String, Object>> summary(@RequestParam(defaultValue = "7") int days) {
        return R.ok(summaryService.summary(days));
    }

    @GetMapping("/events")
    public R<PageResult<AnalyticsAskEvent>> events(@RequestParam(defaultValue = "1") Long page,
                                                   @RequestParam(defaultValue = "20") Long size) {
        return R.ok(summaryService.pageEvents(PageQuery.of(page, size)));
    }

    @GetMapping("/insights")
    public R<PageResult<FlywheelInsight>> insights(@RequestParam(defaultValue = "1") Long page,
                                                    @RequestParam(defaultValue = "20") Long size,
                                                    @RequestParam(required = false) String status) {
        return R.ok(summaryService.pageInsights(PageQuery.of(page, size), status));
    }

    @PostMapping("/insights/refresh")
    public R<Map<String, Object>> refreshInsights() {
        projectAuthorizationService.assertPermission(ProjectPermission.GOVERNANCE_DECIDE);
        return R.ok(insightService.refresh());
    }

    @PostMapping("/insights/{id}/dismiss")
    public R<FlywheelInsight> dismiss(@PathVariable Long id) {
        return R.ok(insightService.dismiss(id));
    }

    @PostMapping("/insights/{id}/apply")
    public R<FlywheelInsight> applyInsight(@PathVariable Long id) {
        projectAuthorizationService.assertPermission(ProjectPermission.GOVERNANCE_DECIDE);
        return R.ok(actionApplyService.apply(id, "manual"));
    }

    @GetMapping("/action-log")
    public R<PageResult<FlywheelActionLog>> actionLog(@RequestParam(defaultValue = "1") Long page,
                                                       @RequestParam(defaultValue = "20") Long size) {
        return R.ok(MapperPage.select(actionLogMapper, new LambdaQueryWrapper<FlywheelActionLog>()
                .eq(FlywheelActionLog::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(FlywheelActionLog::getId), PageQuery.of(page, size)));
    }

    @GetMapping("/config")
    public R<Map<String, Object>> config() {
        return R.ok(Map.of(
                "autoApplyEnabled", flywheelProperties.isAutoApplyEnabled(),
                "allowedInsightTypes", flywheelProperties.getAllowedInsightTypes(),
                "goldenAfterEtl", flywheelProperties.isGoldenAfterEtl(),
                "autoPromoteVerified", flywheelProperties.isAutoPromoteVerified()));
    }

    @PostMapping("/golden/import-pharma")
    public R<Map<String, Object>> importPharma(@RequestParam(required = false) String filePath) {
        projectAuthorizationService.assertPermission(ProjectPermission.GOVERNANCE_DECIDE);
        long projectId = ProjectContextHolder.requireProjectId();
        return R.ok(pharmaGoldenImporter.importPharmaQuestions(projectId, filePath));
    }
}