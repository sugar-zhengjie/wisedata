package com.wisedata.server.warehouse;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.analytics.BiReportStore;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.ChartSpec;
import com.wisedata.core.entity.BiDashboard;
import com.wisedata.core.entity.BiReport;
import com.wisedata.core.mapper.BiDashboardMapper;
import com.wisedata.core.entity.ConversationSession;
import com.wisedata.core.entity.PlatformProject;
import com.wisedata.core.mapper.BiReportMapper;
import com.wisedata.core.project.PlatformProjectService;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.workflow.WorkflowTimelineService;
import com.wisedata.server.bi.BiChartService;
import com.wisedata.server.bi.BiDashboardService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 问数报表落库后，按数据形态自动匹配图形并生成 BI 看板。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HarnessBiDashboardFollowUpService {

    private final HarnessSessionService harnessSessionService;
    private final BiReportMapper biReportMapper;
    private final BiDashboardMapper biDashboardMapper;
    private final BiChartService biChartService;
    private final BiDashboardService biDashboardService;
    private final BiReportStore biReportStore;
    private final WorkflowTimelineService workflowTimelineService;
    private final PlatformProjectService platformProjectService;
    private final ObjectMapper objectMapper;

    /** 同步生成看板（报表保存事件或 Workflow 同步时调用）。 */
    public void afterChartSaved(String sessionKey, String questionHint, Long reportId) {
        if (!StringUtils.hasText(sessionKey)) {
            return;
        }
        ProjectContext previousProject = ProjectContextHolder.get();
        boolean contextSetHere = false;
        try {
            contextSetHere = bindProjectFromSession(sessionKey);
            if (!contextSetHere) {
                ConversationSession session = harnessSessionService.findByKey(sessionKey);
                if (session == null) {
                    failDashboard(sessionKey, "会话不存在");
                } else if (session.getProjectId() == null) {
                    failDashboard(sessionKey, "会话未绑定项目");
                } else {
                    failDashboard(sessionKey, "项目不存在");
                }
                return;
            }

            BiReport report = resolveReport(sessionKey, reportId);
            if (report == null) {
                failDashboard(sessionKey, "未找到会话报表");
                return;
            }

            BiDashboard existingDash = findDashboardForRun(sessionKey, report.getWorkflowRunId());
            if (existingDash != null) {
                workflowTimelineService.updateStep(sessionKey, "bi_dashboard", "success",
                        "看板「" + existingDash.getTitle() + "」", Map.of(
                                "dashboardId", existingDash.getId(),
                                "reportId", report.getId(),
                                "workflowRunId", report.getWorkflowRunId()));
                harnessSessionService.mergeSlots(sessionKey, Map.of("harnessDashboardId", existingDash.getId()));
                return;
            }

            workflowTimelineService.updateStep(sessionKey, "bi_dashboard", "running", "匹配图表并生成看板…", Map.of());
            ChartSpec chart = readChart(report.getChartJson());
            if (chart == null || chart.getData() == null || chart.getData().isEmpty()) {
                biChartService.ensureChartSaved(sessionKey);
                report = resolveReport(sessionKey, reportId);
                if (report != null) {
                    chart = readChart(report.getChartJson());
                }
            }
            AnalyticsQuery query = biReportStore.readQuery(report);
            String question = StringUtils.hasText(questionHint) ? questionHint
                    : (report.getQuestion() != null ? report.getQuestion() : report.getTitle());

            BiDashboardService.DashboardView view = tryComposeDashboard(report, chart, query, question);
            if (view == null) {
                view = saveHeuristicDashboard(report, chart, query, question);
            } else {
                bindDashboardToWorkflow(view.getId(), report);
            }

            workflowTimelineService.updateStep(sessionKey, "bi_dashboard", "success",
                    "看板「" + view.getTitle() + "」", Map.of(
                            "dashboardId", view.getId(),
                            "reportId", report.getId(),
                            "workflowRunId", report.getWorkflowRunId()));
            harnessSessionService.mergeSlots(sessionKey, Map.of("harnessDashboardId", view.getId()));
            log.info("harness dashboard created session={} dashboardId={} reportId={}",
                    sessionKey, view.getId(), report.getId());
        } catch (Exception ex) {
            log.warn("harness dashboard follow-up failed session={}: {}", sessionKey, ex.getMessage(), ex);
            failDashboard(sessionKey, ex.getMessage());
        } finally {
            if (contextSetHere) {
                if (previousProject != null) {
                    ProjectContextHolder.set(previousProject);
                } else {
                    ProjectContextHolder.clear();
                }
            }
        }
    }

    /** 按会话主键绑定项目（异步线程池无 HTTP Filter 时必须走此路径）。 */
    private boolean bindProjectFromSession(String sessionKey) {
        ConversationSession session = harnessSessionService.findByKey(sessionKey);
        if (session == null || session.getProjectId() == null) {
            return false;
        }
        PlatformProject project = platformProjectService.getById(session.getProjectId());
        if (project == null) {
            return false;
        }
        ProjectContextHolder.set(new ProjectContext(project.getId(), project.getCode()));
        return true;
    }

    private BiDashboardService.DashboardView tryComposeDashboard(BiReport report, ChartSpec chart,
                                                                 AnalyticsQuery query, String question) {
        String columns = chart != null && chart.getData() != null && !chart.getData().isEmpty()
                ? String.join("、", chart.getData().getFirst().keySet())
                : "";
        String dims = query != null && query.getDimensions() != null
                ? String.join("、", query.getDimensions()) : "";
        String prompt = """
                为问数报表 ID %d 自动组看板（只使用这一张报表，可重复多次不同 chartType）。
                用户问题：%s
                维度：%s
                数据列：%s
                规则：必须含 table 展示交叉明细；人数/计数用 bar 或 stacked_bar；仅一个分类维度且类目少用 bar，类目多用 bar_horizontal；
                平均值、比率类可用 line 或 bar；若有两个分类维度优先 stacked_bar 展示人数。
                标题简短中文。
                """.formatted(report.getId(), question, dims, columns).trim();
        try {
            return biDashboardService.compose(null, prompt);
        } catch (Exception ex) {
            log.debug("dashboard compose skipped, use heuristic: {}", ex.getMessage());
            return null;
        }
    }

    private BiDashboardService.DashboardView saveHeuristicDashboard(BiReport report, ChartSpec chart,
                                                                    AnalyticsQuery query, String question) {
        List<String> chartTypes = suggestChartTypes(report, chart, query);
        List<Long> reportIds = new ArrayList<>();
        for (int i = 0; i < chartTypes.size(); i++) {
            reportIds.add(report.getId());
        }
        String title = dashboardTitle(question, report.getTitle());
        return biDashboardService.save(title, reportIds, chartTypes, null, null, null,
                report.getSessionKey(), report.getWorkflowRunId(), report.getUserTurnIndex());
    }

    /**
     * 根据维度个数、度量列与问句关键词推荐看板内图形组合。
     */
    static List<String> suggestChartTypes(BiReport report, ChartSpec chart, AnalyticsQuery query) {
        Set<String> types = new LinkedHashSet<>();
        types.add("table");

        int dimCount = query != null && query.getDimensions() != null ? query.getDimensions().size() : 0;
        if (dimCount == 0 && chart != null && chart.getXField() != null) {
            dimCount = chart.getXField().size();
        }
        int rowCount = chart != null && chart.getData() != null ? chart.getData().size() : 0;
        String blob = ((questionBlob(report)) + " " + columnBlob(chart)).toLowerCase(Locale.ROOT);

        if (blob.contains("人数") || blob.contains("count") || blob.contains("_cnt") || blob.contains("受试者")) {
            if (dimCount >= 2) {
                types.add("stacked_bar");
            } else if (rowCount > 0 && rowCount <= 12) {
                types.add("bar");
            } else {
                types.add("bar_horizontal");
            }
        }
        if (blob.contains("平均") || blob.contains("avg") || blob.contains("bmi") || blob.contains("age")) {
            types.add(dimCount >= 2 ? "line" : "bar");
        }
        if (chart != null && StringUtils.hasText(chart.getChartType()) && !"table".equalsIgnoreCase(chart.getChartType())) {
            types.add(chart.getChartType());
        }
        if (types.size() == 1) {
            types.add(rowCount > 0 && rowCount <= 10 ? "bar" : "bar_horizontal");
        }
        return new ArrayList<>(types);
    }

    private static String questionBlob(BiReport report) {
        if (report == null) {
            return "";
        }
        return (report.getQuestion() == null ? "" : report.getQuestion())
                + (report.getTitle() == null ? "" : report.getTitle());
    }

    private static String columnBlob(ChartSpec chart) {
        if (chart == null || chart.getData() == null || chart.getData().isEmpty()) {
            return "";
        }
        return String.join(" ", chart.getData().getFirst().keySet());
    }

    private void bindDashboardToWorkflow(Long dashboardId, BiReport report) {
        if (dashboardId == null || report == null || report.getWorkflowRunId() == null) {
            return;
        }
        BiDashboard dash = biDashboardMapper.selectById(dashboardId);
        if (dash == null) {
            return;
        }
        dash.setSessionKey(report.getSessionKey());
        dash.setWorkflowRunId(report.getWorkflowRunId());
        dash.setUserTurnIndex(report.getUserTurnIndex());
        biDashboardMapper.updateById(dash);
    }

    private BiDashboard findDashboardForRun(String sessionKey, Long workflowRunId) {
        if (!StringUtils.hasText(sessionKey) || workflowRunId == null) {
            return null;
        }
        long projectId = ProjectContextHolder.requireProjectId();
        return biDashboardMapper.selectOne(new LambdaQueryWrapper<BiDashboard>()
                .eq(BiDashboard::getProjectId, projectId)
                .eq(BiDashboard::getSessionKey, sessionKey)
                .eq(BiDashboard::getWorkflowRunId, workflowRunId)
                .last("LIMIT 1"));
    }

    private BiReport resolveReport(String sessionKey, Long reportId) {
        if (reportId != null) {
            try {
                return biReportStore.require(reportId);
            } catch (RuntimeException ignored) {
                // fall through to session lookup within current project
            }
        }
        long projectId = ProjectContextHolder.requireProjectId();
        return biReportMapper.selectOne(new LambdaQueryWrapper<BiReport>()
                .eq(BiReport::getProjectId, projectId)
                .eq(BiReport::getSessionKey, sessionKey)
                .orderByDesc(BiReport::getId)
                .last("LIMIT 1"));
    }

    private ChartSpec readChart(String json) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            return objectMapper.readValue(json, ChartSpec.class);
        } catch (Exception e) {
            return null;
        }
    }

    private void failDashboard(String sessionKey, String message) {
        workflowTimelineService.updateStep(sessionKey, "bi_dashboard", "failed", message, Map.of());
    }

    private static String stepStatus(List<Map<String, Object>> steps, String id) {
        if (steps == null) {
            return null;
        }
        for (Map<String, Object> s : steps) {
            if (id.equals(s.get("id"))) {
                return s.get("status") != null ? s.get("status").toString() : null;
            }
        }
        return null;
    }

    private static String dashboardTitle(String question, String reportTitle) {
        if (StringUtils.hasText(question)) {
            String q = question.trim().replaceAll("\\s+", " ");
            if (q.length() > 32) {
                q = q.substring(0, 29) + "…";
            }
            return "问数看板·" + q;
        }
        if (StringUtils.hasText(reportTitle)) {
            return "问数看板·" + reportTitle;
        }
        return "问数看板";
    }
}