package com.wisedata.server.bi;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.common.context.UserContextHolder;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.analytics.AnalyticsExecutionService;
import com.wisedata.core.analytics.AnalyticsSchedules;
import com.wisedata.core.analytics.BiReportStore;
import com.wisedata.core.analytics.RowPolicyService;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.DashboardFilter;
import com.wisedata.core.entity.BiDashboard;
import com.wisedata.core.entity.BiDashboardItem;
import com.wisedata.core.entity.BiReport;
import com.wisedata.core.mapper.BiDashboardItemMapper;
import com.wisedata.core.mapper.BiDashboardMapper;
import com.wisedata.core.mapper.BiReportMapper;
import com.wisedata.core.model.AiModelRegistry;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class BiDashboardService {

    private static final Set<String> CHART_TYPES = Set.of(
            "bar", "bar_horizontal", "stacked_bar", "line", "area", "pie", "rose",
            "funnel", "radar", "dual_axis", "kpi", "table");
    private static final List<Map.Entry<String, String>> CHART_WORDS = List.of(
            Map.entry("条形", "bar_horizontal"),
            Map.entry("堆叠", "stacked_bar"),
            Map.entry("双轴", "dual_axis"),
            Map.entry("折线", "line"),
            Map.entry("面积", "area"),
            Map.entry("玫瑰", "rose"),
            Map.entry("饼", "pie"),
            Map.entry("漏斗", "funnel"),
            Map.entry("雷达", "radar"),
            Map.entry("指标卡", "kpi"),
            Map.entry("指标", "kpi"),
            Map.entry("表格", "table"),
            Map.entry("柱", "bar"));
    private static final String COMPOSE_SYSTEM = """
            你是 BI 看板编排器。只输出一个 JSON 对象，不要 Markdown，不要解释。
            从给定报表里挑选，组成一块看板。同一张报表可以出现多次，用不同 chartType 展示。
            chartType 只能是 bar、bar_horizontal、stacked_bar、line、area、pie、rose、funnel、radar、dual_axis、kpi、table。
            reportId 必须来自报表清单。用户没指定图形时，沿用该报表自己的 chartType。
            用户点名要几种图形时，让对应报表按这些图形各出现一次。
            报表清单含 metricCode 时优先视为已发布指标口径，可同一 reportId 多种 chartType。
            对不上任何报表时 items 为空数组。
            格式：{"title":"","items":[{"reportId":1,"chartType":"bar"}]}
            """;

    private final BiDashboardMapper dashboardMapper;
    private final BiDashboardItemMapper itemMapper;
    private final BiReportMapper reportMapper;
    private final BiReportStore biReportStore;
    private final AnalyticsExecutionService analyticsExecutionService;
    private final RowPolicyService rowPolicyService;
    private final ObjectMapper objectMapper;
    private final AiModelRegistry aiModelRegistry;
    private final BiChartCardAssembler chartCardAssembler;

    public List<BiDashboard> list() {
        List<BiDashboard> rows = dashboardMapper.selectList(new LambdaQueryWrapper<BiDashboard>()
                .eq(BiDashboard::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(BiDashboard::getId));
        for (BiDashboard row : rows) {
            Long count = itemMapper.selectCount(new LambdaQueryWrapper<BiDashboardItem>()
                    .eq(BiDashboardItem::getDashboardId, row.getId()));
            row.setItemCount(count == null ? 0 : count.intValue());
        }
        return rows;
    }

    public PageResult<BiDashboard> page(PageQuery query) {
        PageResult<BiDashboard> page = MapperPage.select(dashboardMapper, new LambdaQueryWrapper<BiDashboard>()
                .eq(BiDashboard::getProjectId, ProjectContextHolder.requireProjectId())
                .orderByDesc(BiDashboard::getId), query);
        for (BiDashboard row : page.getRecords()) {
            Long count = itemMapper.selectCount(new LambdaQueryWrapper<BiDashboardItem>()
                    .eq(BiDashboardItem::getDashboardId, row.getId()));
            row.setItemCount(count == null ? 0 : count.intValue());
        }
        return page;
    }

    public DashboardView get(Long id) {
        return run(id, null, false);
    }

    public DashboardView save(String title, List<Long> reportIds, DashboardFilter filters, String cron, String timezone) {
        return save(title, reportIds, null, filters, cron, timezone);
    }

    public DashboardView save(String title, List<Long> reportIds, List<String> chartTypes, DashboardFilter filters, String cron, String timezone) {
        return save(title, reportIds, chartTypes, filters, cron, timezone, null, null, null);
    }

    public DashboardView save(String title, List<Long> reportIds, List<String> chartTypes, DashboardFilter filters,
                              String cron, String timezone,
                              String sessionKey, Long workflowRunId, Integer userTurnIndex) {
        BiDashboard dashboard = new BiDashboard();
        dashboard.setProjectId(ProjectContextHolder.requireProjectId());
        dashboard.setSessionKey(sessionKey);
        dashboard.setWorkflowRunId(workflowRunId);
        dashboard.setUserTurnIndex(userTurnIndex);
        dashboard.setTitle(title == null || title.isBlank() ? "看板" : title.trim());
        dashboard.setCreatedAt(LocalDateTime.now());
        writeSchedule(dashboard, cron, timezone);
        try {
            dashboard.setFiltersJson(objectMapper.writeValueAsString(filters == null ? new DashboardFilter() : filters));
        } catch (Exception ex) {
            throw new BizException("failed to save dashboard filters");
        }
        dashboardMapper.insert(dashboard);
        replaceItems(dashboard.getId(), reportIds, chartTypes);
        return get(dashboard.getId());
    }

    public DashboardView update(Long id, String title, List<Long> reportIds, DashboardFilter filters, String cron, String timezone) {
        return update(id, title, reportIds, null, filters, cron, timezone);
    }

    public DashboardView update(Long id, String title, List<Long> reportIds, List<String> chartTypes,
                                DashboardFilter filters, String cron, String timezone) {
        BiDashboard dashboard = require(id);
        if (title != null && !title.isBlank()) {
            dashboard.setTitle(title.trim());
        }
        if (filters != null) {
            try {
                dashboard.setFiltersJson(objectMapper.writeValueAsString(filters));
            } catch (Exception ex) {
                throw new BizException("failed to save dashboard filters");
            }
        }
        if (cron != null) {
            writeSchedule(dashboard, cron, timezone);
        }
        dashboardMapper.updateById(dashboard);
        if (reportIds != null) {
            replaceItems(dashboard.getId(), reportIds, chartTypes);
        }
        return get(dashboard.getId());
    }

    public DashboardView compose(Long dashboardId, String prompt) {
        if (prompt == null || prompt.isBlank()) {
            throw new BizException("请说明要怎样组合看板");
        }
        long projectId = ProjectContextHolder.requireProjectId();
        List<BiReport> reports = reportMapper.selectList(new LambdaQueryWrapper<BiReport>()
                .eq(BiReport::getProjectId, projectId)
                .orderByDesc(BiReport::getId)
                .last("LIMIT 40"));
        if (reports.isEmpty()) {
            throw new BizException("还没有报表。先在问数里生成报表，再来组看板");
        }
        ComposePlan plan = askModel(prompt.trim(), reports);
        if (plan.items.isEmpty()) {
            plan = fallbackPlan(prompt.trim(), reports);
        }
        if (plan.items.isEmpty()) {
            throw new BizException("没有对上现有报表。可以说报表名称，以及要柱状图、饼图还是折线图");
        }
        List<Long> reportIds = plan.items.stream().map(item -> item.reportId).toList();
        List<String> chartTypes = plan.items.stream().map(item -> item.chartType).toList();
        if (dashboardId != null) {
            String title = plan.title == null || plan.title.isBlank() ? null : plan.title;
            return update(dashboardId, title, reportIds, chartTypes, null, null, null);
        }
        String title = plan.title == null || plan.title.isBlank() ? prompt.trim() : plan.title;
        if (title.length() > 40) {
            title = title.substring(0, 40);
        }
        return save(title, reportIds, chartTypes, new DashboardFilter(), null, null);
    }

    private static final String PATCH_SYSTEM = """
            你是 BI 看板局部编辑助手。只输出 JSON，不要 markdown。
            根据用户对当前看板卡片的修改要求，输出要变更的卡片（0-based index）与新 chartType。
            chartType 只能是 bar、bar_horizontal、stacked_bar、line、area、pie、rose、funnel、radar、dual_axis、kpi、table。
            格式：{"items":[{"index":0,"chartType":"pie"}]}
            只改用户点名的卡片，不要重做整张看板。
            """;

    public DashboardView patchAi(Long dashboardId, String prompt) {
        if (prompt == null || prompt.isBlank()) {
            throw new BizException("请说明要如何修改看板");
        }
        require(dashboardId);
        List<BiDashboardItem> items = itemMapper.selectList(new LambdaQueryWrapper<BiDashboardItem>()
                .eq(BiDashboardItem::getDashboardId, dashboardId)
                .orderByAsc(BiDashboardItem::getRowIndex)
                .orderByAsc(BiDashboardItem::getColIndex));
        if (items.isEmpty()) {
            throw new BizException("看板还没有卡片");
        }
        StringBuilder catalog = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            BiDashboardItem item = items.get(i);
            BiReport report = reportMapper.selectById(item.getReportId());
            catalog.append(i).append(" | chartType=").append(item.getChartType())
                    .append(" | ").append(report != null ? report.getTitle() : "report")
                    .append('\n');
        }
        try {
            String raw = aiModelRegistry.getChatModel()
                    .call(new Prompt(List.of(
                            new SystemMessage(PATCH_SYSTEM),
                            new UserMessage("当前看板卡片（index | chartType | 标题）：\n" + catalog + "\n修改要求：\n" + prompt.trim()))))
                    .getResult().getOutput().getText();
            applyPatchPlan(raw, items);
        } catch (Exception ex) {
            log.warn("dashboard patch-ai failed: {}", ex.getMessage());
            throw new BizException("无法理解修改要求，请说明第几块、改成什么图");
        }
        return run(dashboardId, null, false);
    }

    private void applyPatchPlan(String raw, List<BiDashboardItem> items) throws Exception {
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new BizException("invalid patch json");
        }
        JsonNode root = objectMapper.readTree(raw.substring(start, end + 1));
        for (JsonNode node : root.path("items")) {
            int index = node.path("index").asInt(-1);
            if (index < 0 || index >= items.size()) {
                continue;
            }
            String chartType = normalizeChartType(node.path("chartType").asText(null));
            if (chartType == null) {
                continue;
            }
            BiDashboardItem item = items.get(index);
            item.setChartType(chartType);
            itemMapper.updateById(item);
        }
    }

    public void delete(Long id) {
        require(id);
        itemMapper.delete(new LambdaQueryWrapper<BiDashboardItem>().eq(BiDashboardItem::getDashboardId, id));
        dashboardMapper.deleteById(id);
    }

    public void deleteBatch(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        for (Long id : ids) {
            if (id != null) {
                delete(id);
            }
        }
    }

    public DashboardView run(Long id, DashboardFilter override, boolean persist) {
        BiDashboard dashboard = require(id);
        DashboardFilter shared = readFilters(dashboard.getFiltersJson());
        if (override != null) {
            shared = mergeFilters(shared, override);
        }
        List<BiDashboardItem> items = itemMapper.selectList(new LambdaQueryWrapper<BiDashboardItem>()
                .eq(BiDashboardItem::getDashboardId, id)
                .orderByAsc(BiDashboardItem::getRowIndex)
                .orderByAsc(BiDashboardItem::getColIndex));
        DashboardView view = new DashboardView();
        view.setId(dashboard.getId());
        view.setTitle(dashboard.getTitle());
        view.setCreatedAt(dashboard.getCreatedAt());
        view.setFilters(shared);
        view.setCronExpr(dashboard.getCronExpr());
        view.setTimezone(dashboard.getTimezone());
        List<BiChartCard> cards = new ArrayList<>();
        for (BiDashboardItem item : items) {
            cards.add(runItem(item, shared, persist));
        }
        view.setItems(cards);
        return view;
    }

    private BiChartCard runItem(BiDashboardItem item, DashboardFilter shared, boolean persist) {
        BiReport report = reportMapper.selectById(item.getReportId());
        BiChartCard card = new BiChartCard();
        card.setId("dash-" + item.getId());
        card.setReportId(item.getReportId());
        if (report != null) {
            card.setCreatedAt(report.getCreatedAt());
        }
        if (report == null) {
            card.setError("报表不存在");
            return card;
        }
        card.setQuestion(report.getQuestion());
        card.setTitle(report.getTitle());
        AnalyticsQuery query = biReportStore.readQuery(report);
        if (query == null) {
            com.wisedata.core.analytics.dto.ChartSpec cached = readChart(item.getChartJson() != null ? item.getChartJson() : report.getChartJson());
            applyItemChartType(cached, item);
            card.setChart(cached);
            card.setChartType(cached != null ? cached.getChartType() : item.getChartType());
            card.setNarrative(item.getNarrative() != null ? item.getNarrative() : report.getNarrative());
            card.setError("报表没有可重跑的查询");
            chartCardAssembler.attachTrustFields(card, null, report);
            return card;
        }
        AnalyticsQuery merged = DashboardFilter.merge(query, shared);
        try {
            AnalyticsExecution execution = analyticsExecutionService.execute(merged, true);
            if (execution.isSuccess()) {
                applyItemChartType(execution.getChart(), item);
                card.setChart(execution.getChart());
                card.setNarrative(execution.getNarrative());
                card.setQuery(execution.getQuery());
                card.setChartType(execution.getChart() == null ? item.getChartType() : execution.getChart().getChartType());
                card.setTitle(report.getTitle());
                chartCardAssembler.attachTrustFields(card, execution, report);
                if (persist) {
                    item.setChartJson(objectMapper.writeValueAsString(execution.getChart()));
                    item.setNarrative(execution.getNarrative());
                    item.setRefreshedAt(LocalDateTime.now());
                    itemMapper.updateById(item);
                }
            } else {
                card.setError(execution.getMessage());
                card.setChart(fallbackChart(item, query));
                chartCardAssembler.attachTrustFields(card, execution, report);
            }
        } catch (Exception ex) {
            card.setError(ex.getMessage());
            card.setChart(fallbackChart(item, query));
            chartCardAssembler.attachTrustFields(card, null, report);
        }
        return card;
    }

    private void replaceItems(Long dashboardId, List<Long> reportIds, List<String> chartTypes) {
        itemMapper.delete(new LambdaQueryWrapper<BiDashboardItem>().eq(BiDashboardItem::getDashboardId, dashboardId));
        if (reportIds == null) {
            return;
        }
        int index = 0;
        for (int i = 0; i < reportIds.size(); i++) {
            Long reportId = reportIds.get(i);
            if (reportId == null) {
                continue;
            }
            BiReport report = reportMapper.selectById(reportId);
            if (report == null || report.getProjectId() == null
                    || report.getProjectId() != ProjectContextHolder.requireProjectId()) {
                continue;
            }
            BiDashboardItem item = new BiDashboardItem();
            item.setDashboardId(dashboardId);
            item.setReportId(reportId);
            item.setRowIndex(index / 2);
            item.setColIndex((index % 2) * 12);
            item.setColSpan(12);
            String requested = chartTypes != null && i < chartTypes.size() ? chartTypes.get(i) : null;
            item.setChartType(normalizeChartType(requested != null ? requested : report.getChartType()));
            itemMapper.insert(item);
            index++;
        }
    }

    private static void applyItemChartType(com.wisedata.core.analytics.dto.ChartSpec chart, BiDashboardItem item) {
        if (chart == null || item.getChartType() == null || item.getChartType().isBlank()) {
            return;
        }
        chart.setChartType(item.getChartType());
    }

    private ComposePlan askModel(String prompt, List<BiReport> reports) {
        StringBuilder catalog = new StringBuilder();
        for (BiReport report : reports) {
            AnalyticsQuery q = biReportStore.readQuery(report);
            String metric = q != null && q.getMetricCode() != null ? q.getMetricCode() : "";
            String metricName = q != null && q.getMetricName() != null ? q.getMetricName() : "";
            catalog.append(report.getId())
                    .append(" | ").append(report.getChartType() == null ? "bar" : report.getChartType())
                    .append(" | metric=").append(metric)
                    .append(" | ").append(metricName)
                    .append(" | dataset=").append(report.getDatasetId() == null ? "" : report.getDatasetId())
                    .append(" | ").append(report.getTitle() == null ? "" : report.getTitle())
                    .append(" | ").append(report.getQuestion() == null ? "" : report.getQuestion())
                    .append('\n');
        }
        try {
            String raw = aiModelRegistry.getChatModel()
                    .call(new Prompt(List.of(
                            new SystemMessage(COMPOSE_SYSTEM),
                            new UserMessage("报表清单（id | chartType | 标题 | 问题）：\n" + catalog + "\n用户要求：\n" + prompt))))
                    .getResult().getOutput().getText();
            return parsePlan(raw, reports);
        } catch (Exception ex) {
            log.warn("dashboard compose model failed: {}", ex.getMessage());
            return new ComposePlan(null, List.of());
        }
    }

    private ComposePlan parsePlan(String raw, List<BiReport> reports) {
        ComposePlan plan = new ComposePlan(null, new ArrayList<>());
        if (raw == null || raw.isBlank()) {
            return plan;
        }
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return plan;
        }
        Map<Long, BiReport> byId = new LinkedHashMap<>();
        for (BiReport report : reports) {
            byId.put(report.getId(), report);
        }
        try {
            JsonNode root = objectMapper.readTree(raw.substring(start, end + 1));
            plan.title = root.path("title").asText("");
            for (JsonNode node : root.path("items")) {
                long reportId = node.path("reportId").asLong(0);
                BiReport report = byId.get(reportId);
                if (report == null) {
                    continue;
                }
                String chartType = normalizeChartType(node.path("chartType").asText(null));
                if (chartType == null) {
                    chartType = normalizeChartType(report.getChartType());
                }
                plan.items.add(new ComposeItem(reportId, chartType == null ? "bar" : chartType));
            }
        } catch (Exception ex) {
            log.warn("dashboard compose json invalid: {}", ex.getMessage());
        }
        return plan;
    }

    private ComposePlan fallbackPlan(String prompt, List<BiReport> reports) {
        List<String> types = chartTypesIn(prompt);
        List<BiReport> matched = new ArrayList<>();
        for (BiReport report : reports) {
            if (mentionsReport(prompt, report)) {
                matched.add(report);
            }
        }
        if (matched.isEmpty() && reports.size() == 1 && !types.isEmpty()) {
            matched.add(reports.get(0));
        }
        if (matched.isEmpty() && (prompt.contains("全部") || prompt.contains("所有") || prompt.contains("现有"))) {
            matched.addAll(reports.stream().limit(6).toList());
        }
        List<ComposeItem> items = new ArrayList<>();
        if (matched.size() == 1 && types.size() > 1) {
            for (String type : types) {
                items.add(new ComposeItem(matched.get(0).getId(), type));
            }
            return new ComposePlan(null, items);
        }
        String shared = types.size() == 1 ? types.get(0) : null;
        for (int i = 0; i < matched.size(); i++) {
            BiReport report = matched.get(i);
            String type = shared != null ? shared : (i < types.size() ? types.get(i) : normalizeChartType(report.getChartType()));
            items.add(new ComposeItem(report.getId(), type == null ? "bar" : type));
        }
        return new ComposePlan(null, items);
    }

    private static boolean mentionsReport(String prompt, BiReport report) {
        String title = report.getTitle() == null ? "" : report.getTitle();
        String question = report.getQuestion() == null ? "" : report.getQuestion();
        if (!title.isBlank() && prompt.contains(title)) {
            return true;
        }
        String blob = title + question;
        int score = 0;
        for (int i = 0; i < blob.length() - 1; i++) {
            String pair = blob.substring(i, i + 2);
            if (isCjk(pair.charAt(0)) && isCjk(pair.charAt(1)) && prompt.contains(pair)) {
                score += 2;
            }
        }
        return score >= 4;
    }

    private static boolean isCjk(char c) {
        return Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN;
    }

    private static List<String> chartTypesIn(String prompt) {
        List<String> found = new ArrayList<>();
        String rest = prompt;
        while (!rest.isEmpty()) {
            int at = rest.length();
            String hit = null;
            for (Map.Entry<String, String> word : CHART_WORDS) {
                int index = rest.indexOf(word.getKey());
                if (index >= 0 && index < at) {
                    at = index;
                    hit = word.getValue();
                }
            }
            if (hit == null) {
                break;
            }
            if (!found.contains(hit)) {
                found.add(hit);
            }
            rest = rest.substring(at + 1);
        }
        return found;
    }

    private static String normalizeChartType(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String text = raw.trim();
        for (Map.Entry<String, String> word : CHART_WORDS) {
            if (text.contains(word.getKey())) {
                return word.getValue();
            }
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if ("column".equals(lower)) {
            return "bar";
        }
        return CHART_TYPES.contains(lower) ? lower : null;
    }

    private static final class ComposePlan {
        private String title;
        private final List<ComposeItem> items;

        private ComposePlan(String title, List<ComposeItem> items) {
            this.title = title;
            this.items = items;
        }
    }

    private record ComposeItem(long reportId, String chartType) {
    }

    private void writeSchedule(BiDashboard dashboard, String cron, String timezone) {
        if (cron == null || cron.isBlank()) {
            dashboard.setCronExpr(null);
            dashboard.setNextRunAt(null);
            return;
        }
        dashboard.setCronExpr(cron.trim());
        dashboard.setTimezone(timezone == null || timezone.isBlank() ? "Asia/Shanghai" : timezone.trim());
        dashboard.setNextRunAt(AnalyticsSchedules.nextRun(dashboard.getCronExpr(), dashboard.getTimezone()));
    }

    private BiDashboard require(Long id) {
        BiDashboard dashboard = dashboardMapper.selectById(id);
        if (dashboard == null || dashboard.getProjectId() == null
                || dashboard.getProjectId() != ProjectContextHolder.requireProjectId()) {
            throw new BizException("dashboard not found");
        }
        return dashboard;
    }

    private DashboardFilter readFilters(String json) {
        if (json == null || json.isBlank()) {
            return new DashboardFilter();
        }
        try {
            return objectMapper.readValue(json, DashboardFilter.class);
        } catch (Exception ex) {
            return new DashboardFilter();
        }
    }

    private com.wisedata.core.analytics.dto.ChartSpec fallbackChart(BiDashboardItem item, AnalyticsQuery query) {
        if (query.getDatasetId() != null && rowPolicyService.hasPolicies(query.getDatasetId())
                && !UserContextHolder.isPlatformAdmin()) {
            return null;
        }
        return readChart(item.getChartJson());
    }

    private com.wisedata.core.analytics.dto.ChartSpec readChart(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, com.wisedata.core.analytics.dto.ChartSpec.class);
        } catch (Exception ex) {
            return null;
        }
    }

    private DashboardFilter mergeFilters(DashboardFilter base, DashboardFilter override) {
        DashboardFilter merged = new DashboardFilter();
        if (base != null) {
            merged.setTimeStart(base.getTimeStart());
            merged.setTimeEnd(base.getTimeEnd());
            if (base.getFilters() != null) {
                merged.getFilters().addAll(base.getFilters());
            }
        }
        return applyOverride(merged, override);
    }

    private DashboardFilter applyOverride(DashboardFilter base, DashboardFilter override) {
        if (override.getTimeStart() != null) {
            base.setTimeStart(override.getTimeStart());
        }
        if (override.getTimeEnd() != null) {
            base.setTimeEnd(override.getTimeEnd());
        }
        if (override.getFilters() != null) {
            for (var filter : override.getFilters()) {
                base.getFilters().removeIf(existing -> filter.getColumn() != null && filter.getColumn().equals(existing.getColumn()));
                base.getFilters().add(filter);
            }
        }
        return base;
    }

    @Data
    public static class DashboardView {
        private Long id;
        private String title;
        private java.time.LocalDateTime createdAt;
        private DashboardFilter filters;
        private String cronExpr;
        private String timezone;
        private List<BiChartCard> items;
    }
}
