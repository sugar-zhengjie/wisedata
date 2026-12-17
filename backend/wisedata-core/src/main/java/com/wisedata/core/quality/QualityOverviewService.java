package com.wisedata.core.quality;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.dataset.DatasetService;
import com.wisedata.core.entity.DqAlertSubscription;
import com.wisedata.core.entity.DqCheck;
import com.wisedata.core.entity.DqCheckRun;
import com.wisedata.core.entity.DqMonitor;
import com.wisedata.core.entity.PlatformProject;
import com.wisedata.core.mapper.DqAlertSubscriptionMapper;
import com.wisedata.core.mapper.DqCheckMapper;
import com.wisedata.core.mapper.DqCheckRunMapper;
import com.wisedata.core.mapper.DqMonitorMapper;
import com.wisedata.core.mapper.PlatformProjectMapper;
import com.wisedata.core.quality.dto.DqOverview;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class QualityOverviewService {

    private final DatasetService datasetService;
    private final DqMonitorMapper monitorMapper;
    private final DqCheckMapper checkMapper;
    private final DqCheckRunMapper checkRunMapper;
    private final DqAlertSubscriptionMapper subscriptionMapper;
    private final PlatformProjectMapper projectMapper;

    public DqOverview overview() {
        long projectId = ProjectContextHolder.requireProjectId();
        List<DqMonitor> monitors = monitorMapper.selectList(new LambdaQueryWrapper<DqMonitor>()
                .eq(DqMonitor::getProjectId, projectId));
        List<Long> monitorIds = monitors.stream().map(DqMonitor::getId).toList();
        List<DqCheck> checks = monitorIds.isEmpty() ? List.of() : checkMapper.selectList(new LambdaQueryWrapper<DqCheck>()
                .in(DqCheck::getMonitorId, monitorIds));
        List<DqCheckRun> runs = monitorIds.isEmpty() ? List.of() : checkRunMapper.selectList(new LambdaQueryWrapper<DqCheckRun>()
                .in(DqCheckRun::getMonitorId, monitorIds)
                .orderByDesc(DqCheckRun::getId));
        List<DqAlertSubscription> subs = monitorIds.isEmpty() ? List.of() : subscriptionMapper.selectList(
                new LambdaQueryWrapper<DqAlertSubscription>().in(DqAlertSubscription::getMonitorId, monitorIds));
        PlatformProject project = projectMapper.selectById(projectId);
        String label = project == null ? "当前项目" : project.getName();
        return QualityOverviewAssembler.assemble(
                datasetService.listWarehouseSemantic(), monitors, checks, runs, subs, label, LocalDateTime.now());
    }
}
