package com.wisedata.server.flywheel;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.core.analytics.AnalyticsExecutionContext;
import com.wisedata.core.analytics.FlywheelInsightService;
import com.wisedata.core.config.FlywheelProperties;
import com.wisedata.core.entity.FlywheelInsight;
import com.wisedata.core.entity.PlatformProject;
import com.wisedata.core.mapper.FlywheelInsightMapper;
import com.wisedata.core.mapper.PlatformProjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class FlywheelAutoApplyCoordinator {

    private final FlywheelProperties properties;
    private final PlatformProjectMapper projectMapper;
    private final FlywheelInsightMapper insightMapper;
    private final FlywheelActionApplyService actionApplyService;
    private final AnalyticsExecutionContext analyticsExecutionContext;

    @Scheduled(fixedDelay = 900_000)
    public void poll() {
        if (!properties.isAutoApplyEnabled() && !hasProjectOverride()) {
            return;
        }
        List<PlatformProject> projects = projectMapper.selectList(new LambdaQueryWrapper<PlatformProject>()
                .eq(PlatformProject::getEnabled, true));
        for (PlatformProject project : projects) {
            if (!autoApplyForProject(project.getId())) {
                continue;
            }
            try {
                runForProject(project);
            } catch (Exception ex) {
                log.warn("flywheel auto-apply project {} failed: {}", project.getId(), ex.getMessage());
            }
        }
    }

    private void runForProject(PlatformProject project) {
        analyticsExecutionContext.runWithPrincipal(project.getId(), null, "ADMIN", () -> {
            int remaining = properties.getMaxActionsPerRun();
            List<FlywheelInsight> open = insightMapper.selectList(new LambdaQueryWrapper<FlywheelInsight>()
                    .eq(FlywheelInsight::getProjectId, project.getId())
                    .eq(FlywheelInsight::getStatus, "OPEN")
                    .in(FlywheelInsight::getActionStatus,
                            FlywheelInsightService.ACTION_PENDING, FlywheelInsightService.ACTION_NONE)
                    .orderByAsc(FlywheelInsight::getUpdatedAt)
                    .last("LIMIT " + Math.max(1, remaining)));
            for (FlywheelInsight insight : open) {
                if (remaining <= 0) {
                    break;
                }
                if (!properties.isInsightTypeAllowed(insight.getInsightType())) {
                    continue;
                }
                actionApplyService.apply(insight.getId(), "flywheel-auto");
                remaining--;
            }
            return null;
        });
    }

    private boolean autoApplyForProject(long projectId) {
        if (properties.isAutoApplyEnabled()) {
            return true;
        }
        if (!properties.isProjectOverrideEnabled()) {
            return false;
        }
        String ids = properties.getAutoApplyProjectIds();
        if (ids == null || ids.isBlank()) {
            return false;
        }
        Set<String> allowed = new HashSet<>(Arrays.asList(ids.split(",")));
        return allowed.stream().anyMatch(s -> String.valueOf(projectId).equals(s.trim()));
    }

    private boolean hasProjectOverride() {
        return properties.isProjectOverrideEnabled()
                && properties.getAutoApplyProjectIds() != null
                && !properties.getAutoApplyProjectIds().isBlank();
    }
}