package com.wisedata.core.analytics;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.bi.BiChartAutoSaveGate;
import com.wisedata.common.context.ProjectAuthContextHolder;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.context.UserContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AnalyticsFilter;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.entity.BiDashboardItem;
import com.wisedata.core.entity.BiReport;
import com.wisedata.core.mapper.BiDashboardItemMapper;
import com.wisedata.core.mapper.BiReportMapper;
import com.wisedata.common.event.BiReportSavedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class BiReportStore {

    private final BiReportMapper biReportMapper;
    private final BiDashboardItemMapper dashboardItemMapper;
    private final AnalyticsExecutionService analyticsExecutionService;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final ObjectProvider<BiChartAutoSaveGate> autoSaveGate;

    public BiReport upsert(String sessionKey, AnalyticsExecution execution) {
        return upsert(sessionKey, null, null, execution);
    }

    public BiReport upsert(String sessionKey, Long workflowRunId, Integer userTurnIndex, AnalyticsExecution execution) {
        if (execution == null || !execution.isSuccess() || execution.getChart() == null || execution.getQuery() == null) {
            return null;
        }
        BiChartAutoSaveGate gate = autoSaveGate.getIfAvailable();
        if (gate != null && sessionKey != null && !sessionKey.isBlank() && !gate.allowPersist(sessionKey)) {
            return null;
        }
        long projectId = ProjectContextHolder.requireProjectId();
        BiReport report = null;
        if (sessionKey != null && !sessionKey.isBlank()) {
            LambdaQueryWrapper<BiReport> q = new LambdaQueryWrapper<BiReport>()
                    .eq(BiReport::getProjectId, projectId)
                    .eq(BiReport::getSessionKey, sessionKey);
            if (workflowRunId != null) {
                q.eq(BiReport::getWorkflowRunId, workflowRunId);
            } else {
                q.isNull(BiReport::getWorkflowRunId).last("LIMIT 1");
            }
            report = biReportMapper.selectOne(q);
        }
        if (report == null) {
            report = new BiReport();
            report.setProjectId(projectId);
            report.setSessionKey(sessionKey);
            report.setWorkflowRunId(workflowRunId);
            report.setUserTurnIndex(userTurnIndex);
            report.setCreatedAt(LocalDateTime.now());
        }
        if (workflowRunId != null) {
            report.setWorkflowRunId(workflowRunId);
        }
        if (userTurnIndex != null) {
            report.setUserTurnIndex(userTurnIndex);
        }
        fill(report, execution);
        stampSavedPrincipal(report);
        if (report.getId() == null) {
            biReportMapper.insert(report);
        } else {
            biReportMapper.updateById(report);
        }
        if (sessionKey != null && !sessionKey.isBlank()) {
            applicationEventPublisher.publishEvent(new BiReportSavedEvent(
                    this, sessionKey, report.getId(),
                    execution.getQuery().getQuestion(), report.getWorkflowRunId(),
                    com.wisedata.common.context.ProjectContextHolder.get()));
        }
        return report;
    }

    public AnalyticsExecution refresh(Long reportId, boolean persist) {
        BiReport report = require(reportId);
        AnalyticsQuery query = readQuery(report);
        if (query == null) {
            AnalyticsExecution missing = new AnalyticsExecution();
            missing.setSuccess(false);
            missing.setMessage("报表没有可重跑的查询");
            return missing;
        }
        AnalyticsExecution execution = analyticsExecutionService.execute(query, true);
        if (persist && execution.isSuccess()) {
            fill(report, execution);
            biReportMapper.updateById(report);
        }
        return execution;
    }

    public AnalyticsExecution drill(Long reportId, String column, String value) {
        BiReport report = require(reportId);
        AnalyticsQuery query = readQuery(report);
        if (query == null) {
            throw new BizException("报表没有可下钻的查询");
        }
        if (query.getFilters() == null) {
            query.setFilters(new java.util.ArrayList<>());
        }
        query.getFilters().removeIf(filter -> column.equals(filter.getColumn()));
        AnalyticsFilter filter = new AnalyticsFilter();
        filter.setColumn(column);
        filter.setOp("eq");
        filter.setValue(value);
        query.getFilters().add(filter);
        return analyticsExecutionService.execute(query, true);
    }

    public byte[] exportXlsx(Long reportId) {
        AnalyticsExecution execution = refresh(reportId, false);
        if (!execution.isSuccess()) {
            throw new BizException(execution.getMessage() == null ? "导出失败" : execution.getMessage());
        }
        return AnalyticsExcel.write(execution.getChart());
    }

    public AnalyticsQuery readQuery(BiReport report) {
        if (report == null || report.getQueryJson() == null || report.getQueryJson().isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(report.getQueryJson(), AnalyticsQuery.class);
        } catch (Exception ex) {
            return null;
        }
    }

    public BiReport require(Long reportId) {
        BiReport report = biReportMapper.selectById(reportId);
        if (report == null || report.getProjectId() == null
                || report.getProjectId() != ProjectContextHolder.requireProjectId()) {
            throw new BizException("report not found");
        }
        return report;
    }

    public void delete(Long reportId) {
        require(reportId);
        dashboardItemMapper.delete(new LambdaQueryWrapper<BiDashboardItem>()
                .eq(BiDashboardItem::getReportId, reportId));
        biReportMapper.deleteById(reportId);
    }

    public void updateSchedule(Long reportId, String cron, String timezone) {
        require(reportId);
        LambdaUpdateWrapper<BiReport> update = new LambdaUpdateWrapper<BiReport>().eq(BiReport::getId, reportId);
        if (cron == null || cron.isBlank()) {
            update.set(BiReport::getCronExpr, null).set(BiReport::getNextRunAt, null);
        } else {
            String expr = cron.trim();
            String zone = timezone == null || timezone.isBlank() ? "Asia/Shanghai" : timezone.trim();
            update.set(BiReport::getCronExpr, expr)
                    .set(BiReport::getTimezone, zone)
                    .set(BiReport::getNextRunAt, AnalyticsSchedules.nextRun(expr, zone));
        }
        biReportMapper.update(null, update);
    }

    private void stampSavedPrincipal(BiReport report) {
        var user = UserContextHolder.get();
        if (user != null) {
            report.setSavedUserId(user.userId());
        }
        var auth = ProjectAuthContextHolder.get();
        if (auth != null && auth.roleCode() != null && !auth.roleCode().isBlank()) {
            report.setSavedRoleCode(auth.roleCode());
        }
    }

    private void fill(BiReport report, AnalyticsExecution execution) {
        try {
            report.setQuestion(execution.getQuery().getQuestion());
            report.setTitle(execution.getChart().getTitle());
            report.setChartType(execution.getChart().getChartType());
            report.setChartJson(objectMapper.writeValueAsString(execution.getChart()));
            report.setQueryJson(objectMapper.writeValueAsString(execution.getQuery()));
            report.setSqlText(execution.getSql());
            report.setCompareSqlText(execution.getCompareSql());
            if (execution.getProvenance() != null) {
                report.setProvenanceJson(objectMapper.writeValueAsString(execution.getProvenance()));
            }
            report.setNarrative(execution.getNarrative());
            report.setDatasetId(execution.getQuery().getDatasetId());
            report.setRefreshedAt(LocalDateTime.now());
        } catch (Exception ex) {
            throw new BizException("failed to store report");
        }
    }
}
