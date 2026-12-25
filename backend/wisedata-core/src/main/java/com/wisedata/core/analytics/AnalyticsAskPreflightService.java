package com.wisedata.core.analytics;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.entity.DqCheckRun;
import com.wisedata.core.entity.DqMonitor;
import com.wisedata.core.mapper.DqCheckRunMapper;
import com.wisedata.core.mapper.DqMonitorMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AnalyticsAskPreflightService {

    private final DqMonitorMapper monitorMapper;
    private final DqCheckRunMapper checkRunMapper;
    private final AnalyticsProperties analyticsProperties;

    public PreflightResult check(Long datasetId) {
        if (datasetId == null) {
            return PreflightResult.ok();
        }
        List<DqMonitor> monitors = monitorMapper.selectList(new LambdaQueryWrapper<DqMonitor>()
                .eq(DqMonitor::getProjectId, ProjectContextHolder.requireProjectId())
                .eq(DqMonitor::getDatasetId, datasetId)
                .eq(DqMonitor::getEnabled, true));
        if (monitors.isEmpty()) {
            return PreflightResult.ok();
        }
        List<String> messages = new ArrayList<>();
        boolean block = false;
        for (DqMonitor monitor : monitors) {
            DqCheckRun last = checkRunMapper.selectOne(new LambdaQueryWrapper<DqCheckRun>()
                    .eq(DqCheckRun::getMonitorId, monitor.getId())
                    .orderByDesc(DqCheckRun::getId)
                    .last("LIMIT 1"));
            if (last == null) {
                continue;
            }
            if ("FAILED".equalsIgnoreCase(last.getStatus())) {
                messages.add("质量监控「" + monitor.getName() + "」最近一次检查未通过");
                if (analyticsProperties.isDqBlockOnFailedCheck()) {
                    block = true;
                }
            }
        }
        if (messages.isEmpty()) {
            return PreflightResult.ok();
        }
        if (block) {
            log.warn("analytics preflight BLOCK datasetId={} checks={}", datasetId, messages.size());
            return PreflightResult.block(messages);
        }
        log.warn("analytics preflight WARN datasetId={} checks={}", datasetId, messages.size());
        return PreflightResult.warn(messages);
    }

    public record PreflightResult(String status, List<String> messages) {
        static PreflightResult ok() {
            return new PreflightResult("OK", List.of());
        }

        static PreflightResult warn(List<String> messages) {
            return new PreflightResult("WARN", messages);
        }

        static PreflightResult block(List<String> messages) {
            return new PreflightResult("BLOCK", messages);
        }
    }
}