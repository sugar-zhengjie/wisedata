package com.wisedata.core.analytics;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.context.ProjectAuthContextHolder;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.context.UserContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AnalyticsFilter;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.entity.BiReport;
import com.wisedata.core.mapper.BiReportMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class BiReportStore {

    private final BiReportMapper biReportMapper;
    private final AnalyticsExecutionService analyticsExecutionService;
    private final ObjectMapper objectMapper;

    public BiReport upsert(String sessionKey, AnalyticsExecution execution) {
        if (execution == null || !execution.isSuccess() || execution.getChart() == null || execution.getQuery() == null) {
            return null;
        }
        long projectId = ProjectContextHolder.requireProjectId();
        BiReport report = null;
        if (sessionKey != null && !sessionKey.isBlank()) {
            report = biReportMapper.selectOne(new LambdaQueryWrapper<BiReport>()
                    .eq(BiReport::getProjectId, projectId)
                    .eq(BiReport::getSessionKey, sessionKey)
                    .last("LIMIT 1"));
        }
        if (report == null) {
            report = new BiReport();
            report.setProjectId(projectId);
            report.setSessionKey(sessionKey);
            report.setCreatedAt(LocalDateTime.now());
        }
        fill(report, execution);
        stampSavedPrincipal(report);
        if (report.getId() == null) {
            biReportMapper.insert(report);
        } else {
            biReportMapper.updateById(report);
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
            report.setNarrative(execution.getNarrative());
            report.setDatasetId(execution.getQuery().getDatasetId());
            report.setRefreshedAt(LocalDateTime.now());
        } catch (Exception ex) {
            throw new BizException("failed to store report");
        }
    }
}
