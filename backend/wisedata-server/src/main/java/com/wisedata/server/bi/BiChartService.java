package com.wisedata.server.bi;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.bi.BiChartAutoSaveGate;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.common.context.UserContextHolder;
import com.wisedata.common.web.MemoryPages;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.analytics.AnalyticsExecutionService;
import com.wisedata.core.analytics.BiReportStore;
import com.wisedata.core.analytics.RowPolicyService;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.AnalyticsQueryService;
import com.wisedata.core.analytics.BiReportIntent;
import com.wisedata.core.analytics.dto.ChartSpec;
import com.wisedata.core.entity.BiReport;
import com.wisedata.core.entity.ConversationMessage;
import com.wisedata.core.entity.ConversationSession;
import com.wisedata.core.entity.DsDataset;
import com.wisedata.core.mapper.BiReportMapper;
import com.wisedata.core.mapper.ConversationMessageMapper;
import com.wisedata.core.mapper.ConversationSessionMapper;
import com.wisedata.core.mapper.DsDatasetMapper;
import com.wisedata.harness.session.HarnessSessionService;
import com.wisedata.harness.workflow.ConversationChartProbe;
import com.wisedata.harness.workflow.WorkflowRunCoordinator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class BiChartService {

    private final BiReportMapper biReportMapper;
    private final ConversationMessageMapper messageMapper;
    private final ConversationSessionMapper sessionMapper;
    private final DsDatasetMapper datasetMapper;
    private final AnalyticsQueryService analyticsQueryService;
    private final HarnessSessionService harnessSessionService;
    private final BiReportStore biReportStore;
    private final AnalyticsExecutionService analyticsExecutionService;
    private final RowPolicyService rowPolicyService;
    private final ObjectMapper objectMapper;
    private final ObjectProvider<BiChartAutoSaveGate> autoSaveGate;
    private final BiChartCardAssembler chartCardAssembler;

    public PageResult<BiChartCard> pageRecent(PageQuery query) {
        return MemoryPages.slice(listRecent(), query);
    }

    /** 删除已保存报表，并标记对应问数会话不再自动回填 BI 列表。 */
    public void deleteReport(Long reportId) {
        BiReport report = biReportStore.require(reportId);
        String sessionKey = report.getSessionKey();
        biReportStore.delete(reportId);
        if (StringUtils.hasText(sessionKey)) {
            harnessSessionService.dismissBiChart(sessionKey);
        }
    }

    public List<BiChartCard> listRecent() {
        Long projectId = ProjectContextHolder.requireProjectId();
        List<BiReport> reports = biReportMapper.selectList(new LambdaQueryWrapper<BiReport>()
                .eq(BiReport::getProjectId, projectId)
                .orderByDesc(BiReport::getId)
                .last("LIMIT 40"));
        List<BiChartCard> cards = new ArrayList<>();
        for (BiReport report : reports) {
            BiChartCard card = present(report);
            if (card != null) {
                cards.add(card);
            }
        }
        if (!cards.isEmpty()) {
            return cards;
        }
        return cardsFromSessions(projectId);
    }

    private List<BiChartCard> cardsFromSessions(Long projectId) {
        List<BiChartCard> cards = new ArrayList<>();
        Set<String> sessionsWithChart = new HashSet<>();

        List<ConversationMessage> chartMessages = messageMapper.selectList(new LambdaQueryWrapper<ConversationMessage>()
                .like(ConversationMessage::getEventsJson, "chart_spec")
                .orderByDesc(ConversationMessage::getId)
                .last("LIMIT 40"));
        Map<Long, ConversationSession> sessions = loadSessions(chartMessages.stream()
                .map(ConversationMessage::getSessionId).distinct().toList());
        for (ConversationMessage message : chartMessages) {
            ConversationSession session = sessions.get(message.getSessionId());
            if (session == null || !sessionInProject(session, projectId) || chartDismissed(session.getSessionKey())) {
                continue;
            }
            ChartSpec chart = extractChart(message.getEventsJson());
            if (chart == null || chart.getData() == null || chart.getData().isEmpty()) {
                continue;
            }
            trim(chart);
            BiChartCard card = new BiChartCard();
            card.setSessionKey(session.getSessionKey());
            card.setQuestion(firstUserQuestion(session.getId()));
            card.setTitle(chart.getTitle() != null ? chart.getTitle() : "查询结果");
            card.setChartType(chart.getChartType());
            card.setSource("chart_spec");
            card.setCreatedAt(message.getCreatedAt());
            card.setChart(chart);
            linkSavedReport(projectId, card, session.getSessionKey(), card.getQuestion(), chart);
            cards.add(card);
            sessionsWithChart.add(session.getSessionKey());
        }

        List<ConversationSession> recent = sessionMapper.selectList(new LambdaQueryWrapper<ConversationSession>()
                .eq(ConversationSession::getProjectId, projectId)
                .orderByDesc(ConversationSession::getUpdatedAt)
                .last("LIMIT 20"));
        for (ConversationSession session : recent) {
            if (sessionsWithChart.contains(session.getSessionKey()) || chartDismissed(session.getSessionKey())) {
                continue;
            }
            if (!sessionInProject(session, projectId)) {
                continue;
            }
            Long datasetId = activeDatasetId(session.getSlotsJson());
            if (datasetId == null) {
                continue;
            }
            DsDataset dataset = datasetMapper.selectById(datasetId);
            if (dataset == null || dataset.getProjectId() == null || !dataset.getProjectId().equals(projectId)) {
                continue;
            }
            try {
                String question = firstUserQuestion(session.getId());
                var preview = analyticsQueryService.previewDataset(datasetId, 500);
                ChartSpec chart = analyticsQueryService.buildChartFromQuery(preview, dataset.getName(), question);
                String source = "dataset_preview";
                if (!analyticsQueryService.hasNumericMeasure(preview)) {
                    ChartSpec related = chartFromRelatedDataset(projectId, datasetId, question, preview.getRows());
                    if (related != null && related.getData() != null && !related.getData().isEmpty()) {
                        chart = related;
                        source = "question_aggregate";
                    }
                }
                if (chart.getData() == null || chart.getData().isEmpty()) {
                    continue;
                }
                trim(chart);
                BiChartCard card = new BiChartCard();
                card.setSessionKey(session.getSessionKey());
                card.setQuestion(question);
                card.setTitle(StringUtils.hasText(question) ? question : chart.getTitle());
                card.setChartType(chart.getChartType());
                card.setSource(source);
                card.setCreatedAt(session.getUpdatedAt());
                card.setChart(chart);
                linkSavedReport(projectId, card, session.getSessionKey(), question, chart);
                cards.add(card);
            } catch (RuntimeException ex) {
                log.warn("skip bi preview dataset {}: {}", datasetId, ex.getMessage());
            }
        }
        return cards;
    }

    /**
     * 问数不用写「画柱状图」。按问题自动匹配图形，并写入会话，BI 报表可以直接打开。
     */
    public ChartSpec ensureChartSaved(String sessionKey) {
        if (!StringUtils.hasText(sessionKey) || chartDismissed(sessionKey)) {
            return null;
        }
        List<ConversationMessage> sessionMessages = harnessSessionService.listMessages(sessionKey);
        if (ConversationChartProbe.clarifySinceLastUserWithoutChart(sessionMessages)) {
            return null;
        }
        ConversationSession session = sessionMapper.selectOne(new LambdaQueryWrapper<ConversationSession>()
                .eq(ConversationSession::getSessionKey, sessionKey));
        if (session == null) {
            return null;
        }
        Long currentProjectId = ProjectContextHolder.requireProjectId();
        if (!sessionInProject(session, currentProjectId)) {
            return null;
        }
        ChartSpec fromReport = latestReportChart(sessionKey, currentProjectId);
        if (fromReport != null && fromReport.getData() != null && !fromReport.getData().isEmpty()) {
            return fromReport;
        }
        Object raw = harnessSessionService.findSlotsOrEmpty(sessionKey).get("analyticsQuery");
        if (raw != null) {
            log.warn("ensureChartSaved: analytics report missing but query slot present; "
                    + "skipping replay execute session={}", sessionKey);
        }
        List<ConversationMessage> messages = messageMapper.selectList(new LambdaQueryWrapper<ConversationMessage>()
                .eq(ConversationMessage::getSessionId, session.getId())
                .orderByAsc(ConversationMessage::getId));
        for (int i = messages.size() - 1; i >= 0; i--) {
            ConversationMessage message = messages.get(i);
            ChartSpec existing = extractChart(message.getEventsJson());
            if (existing != null && existing.getData() != null && !existing.getData().isEmpty()) {
                saveReport(currentProjectId, sessionKey, questionForAutoChart(sessionKey, session.getId()), existing);
                return existing;
            }
        }
        Long datasetId = activeDatasetId(session.getSlotsJson());
        if (datasetId == null) {
            return null;
        }
        DsDataset dataset = datasetMapper.selectById(datasetId);
        if (dataset == null || dataset.getProjectId() == null) {
            return null;
        }
        String question = questionForAutoChart(sessionKey, session.getId());
        ChartSpec chart;
        try {
            var preview = analyticsQueryService.previewDataset(datasetId, 500);
            chart = analyticsQueryService.buildChartFromQuery(preview, dataset.getName(), question);
            if (!analyticsQueryService.hasNumericMeasure(preview)) {
                ChartSpec related = chartFromRelatedDataset(dataset.getProjectId(), datasetId, question, preview.getRows());
                if (related != null && related.getData() != null && !related.getData().isEmpty()) {
                    chart = related;
                }
            }
        } catch (RuntimeException ex) {
            log.warn("auto chart failed session {}: {}", sessionKey, ex.getMessage());
            return null;
        }
        if (chart == null || chart.getData() == null || chart.getData().isEmpty()) {
            return null;
        }
        trim(chart);
        if (StringUtils.hasText(question)) {
            chart.setTitle(question);
        }
        try {
            String events = objectMapper.writeValueAsString(List.of(Map.of(
                    "type", "chart_spec",
                    "payload", Map.of("chart", chart))));
            harnessSessionService.appendMessage(sessionKey, "assistant",
                    chartLead(question) + chartKind(chart) + "。",
                    "ANALYTICS", events);
            saveReport(dataset.getProjectId(), sessionKey, question, chart);
        } catch (Exception ex) {
            log.warn("save auto chart failed session {}: {}", sessionKey, ex.getMessage());
        }
        return chart;
    }

    /** 仅关联已有 bi_report 行，列表打开时不再从会话消息自动 insert。 */
    private void linkSavedReport(Long projectId, BiChartCard card, String sessionKey, String question, ChartSpec chart) {
        if (projectId == null || card == null || !StringUtils.hasText(sessionKey) || chartDismissed(sessionKey)) {
            return;
        }
        BiReport report = biReportMapper.selectOne(new LambdaQueryWrapper<BiReport>()
                .eq(BiReport::getProjectId, projectId)
                .eq(BiReport::getSessionKey, sessionKey)
                .orderByDesc(BiReport::getId)
                .last("LIMIT 1"));
        if (report != null) {
            card.setReportId(report.getId());
            card.setId("report-" + report.getId());
        } else if (card.getId() == null) {
            card.setId("session-" + sessionKey);
        }
    }

    private void saveReport(Long projectId, String sessionKey, String question, ChartSpec chart) {
        if (projectId == null || chart == null || chartDismissed(sessionKey) || reportExists(sessionKey, projectId)) {
            return;
        }
        try {
            BiReport report = new BiReport();
            report.setProjectId(projectId);
            report.setSessionKey(sessionKey);
            report.setQuestion(question);
            report.setTitle(chart.getTitle() != null ? chart.getTitle() : question);
            report.setChartType(chart.getChartType());
            report.setChartJson(objectMapper.writeValueAsString(chart));
            report.setCreatedAt(LocalDateTime.now());
            biReportMapper.insert(report);
        } catch (Exception ex) {
            log.warn("insert bi_report failed session {}: {}", sessionKey, ex.getMessage());
        }
    }

    private BiChartCard present(BiReport report) {
        ChartSpec chart = readChart(report.getChartJson());
        String narrative = report.getNarrative();
        AnalyticsQuery query = biReportStore.readQuery(report);
        String error = null;
        AnalyticsExecution lastExecution = null;
        if (query != null) {
            try {
                AnalyticsExecution execution = biReportStore.refresh(report.getId(), false);
                lastExecution = execution;
                if (execution.isSuccess() && execution.getChart() != null) {
                    chart = execution.getChart();
                    narrative = execution.getNarrative();
                    query = execution.getQuery();
                } else if (rowPolicyService.hasPolicies(report.getDatasetId()) && !UserContextHolder.isPlatformAdmin()) {
                    chart = null;
                    error = execution.getUserMessage() != null ? execution.getUserMessage() : execution.getMessage();
                } else {
                    error = execution.getUserMessage() != null ? execution.getUserMessage() : execution.getMessage();
                }
            } catch (RuntimeException ex) {
                error = ex.getMessage();
                if (rowPolicyService.hasPolicies(report.getDatasetId()) && !UserContextHolder.isPlatformAdmin()) {
                    chart = null;
                }
            }
        }
        BiChartCard card = new BiChartCard();
        card.setId("report-" + report.getId());
        card.setReportId(report.getId());
        card.setSessionKey(report.getSessionKey());
        card.setQuestion(report.getQuestion());
        card.setTitle(report.getTitle() != null ? report.getTitle() : (chart != null ? chart.getTitle() : "查询结果"));
        card.setChartType(report.getChartType() != null ? report.getChartType() : (chart != null ? chart.getChartType() : null));
        card.setSource("chart_spec");
        card.setCreatedAt(report.getCreatedAt());
        card.setChart(chart);
        card.setNarrative(narrative);
        card.setQuery(query);
        card.setCronExpr(report.getCronExpr());
        card.setError(error);
        chartCardAssembler.attachTrustFields(card, lastExecution, report);
        return card;
    }

    private boolean reportExists(String sessionKey, Long projectId) {
        if (!StringUtils.hasText(sessionKey) || projectId == null) {
            return false;
        }
        Long count = biReportMapper.selectCount(new LambdaQueryWrapper<BiReport>()
                .eq(BiReport::getProjectId, projectId)
                .eq(BiReport::getSessionKey, sessionKey));
        return count != null && count > 0;
    }

    /** 问数会话归属当前项目（优先 session.project_id，旧数据回退数据集所在项目）。 */
    private boolean sessionInProject(ConversationSession session, Long projectId) {
        if (session == null || projectId == null) {
            return false;
        }
        if (session.getProjectId() != null) {
            return projectId.equals(session.getProjectId());
        }
        Long derived = projectIdOf(session);
        return projectId.equals(derived);
    }

    private boolean chartDismissed(String sessionKey) {
        if (!StringUtils.hasText(sessionKey)) {
            return false;
        }
        BiChartAutoSaveGate gate = autoSaveGate.getIfAvailable();
        return gate != null && !gate.allowPersist(sessionKey);
    }

    private Long projectIdOf(ConversationSession session) {
        if (session.getProjectId() != null) {
            return session.getProjectId();
        }
        Long datasetId = activeDatasetId(session.getSlotsJson());
        if (datasetId == null) {
            return null;
        }
        DsDataset dataset = datasetMapper.selectById(datasetId);
        return dataset != null ? dataset.getProjectId() : null;
    }

    private ChartSpec latestReportChart(String sessionKey, long projectId) {
        if (!StringUtils.hasText(sessionKey)) {
            return null;
        }
        BiReport report = biReportMapper.selectOne(new LambdaQueryWrapper<BiReport>()
                .eq(BiReport::getProjectId, projectId)
                .eq(BiReport::getSessionKey, sessionKey)
                .orderByDesc(BiReport::getId)
                .last("LIMIT 1"));
        if (report == null || !StringUtils.hasText(report.getChartJson())) {
            return null;
        }
        return readChart(report.getChartJson());
    }

    private ChartSpec readChart(String json) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            return objectMapper.readValue(json, ChartSpec.class);
        } catch (Exception ex) {
            log.warn("read bi_report chart failed: {}", ex.getMessage());
            return null;
        }
    }

    private static String chartKind(ChartSpec chart) {
        if (chart.getChartType() == null) {
            return "图表";
        }
        return switch (chart.getChartType()) {
            case "line" -> "折线图";
            case "bar" -> "柱状图";
            case "pie" -> "饼图";
            default -> "图表";
        };
    }

    private static String chartLead(String question) {
        return BiReportIntent.parse(question).specified() ? "已按提示制作" : "已按当前结果自动匹配";
    }

    /**
     * 输出列不是数字时，用问题里提到的原始数据集按类别计数，生成柱状图。
     */
    private ChartSpec chartFromRelatedDataset(Long projectId, Long excludeId, String question,
                                              List<Map<String, Object>> outputRows) {
        if (!StringUtils.hasText(question)) {
            return null;
        }
        List<DsDataset> datasets = datasetMapper.selectList(new LambdaQueryWrapper<DsDataset>()
                .eq(DsDataset::getProjectId, projectId)
                .orderByAsc(DsDataset::getId)
                .last("LIMIT 40"));
        DsDataset best = null;
        int bestScore = 0;
        for (DsDataset candidate : datasets) {
            if (candidate.getId() == null || candidate.getId().equals(excludeId)) {
                continue;
            }
            int score = nameOverlap(question, candidate.getName());
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        if (best == null || bestScore < 2) {
            return null;
        }
        try {
            var preview = analyticsQueryService.previewDataset(best.getId(), 500);
            List<Map<String, Object>> rows = relabelPeople(preview.getRows(), outputRows);
            var relabeled = com.wisedata.core.datasource.model.QueryResult.builder()
                    .columns(preview.getColumns())
                    .rows(rows)
                    .totalRows(rows.size())
                    .build();
            ChartSpec chart = analyticsQueryService.buildChartFromQuery(relabeled, question, question);
            chart.setTitle(question);
            return chart;
        } catch (RuntimeException ex) {
            log.warn("related chart skipped dataset {}: {}", best.getId(), ex.getMessage());
            return null;
        }
    }

    private static int nameOverlap(String question, String name) {
        if (!StringUtils.hasText(name)) {
            return 0;
        }
        int score = 0;
        if (question.contains(name)) {
            score += name.length();
        }
        for (int i = 0; i < name.length() - 1; i++) {
            String pair = name.substring(i, i + 2);
            if (isCjk(pair.charAt(0)) && isCjk(pair.charAt(1)) && question.contains(pair)) {
                score += 2;
            }
        }
        return score;
    }

    private static boolean isCjk(char c) {
        return Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN;
    }

    private static List<Map<String, Object>> relabelPeople(List<Map<String, Object>> rows,
                                                           List<Map<String, Object>> outputRows) {
        if (rows == null) {
            return List.of();
        }
        Map<String, String> names = new HashMap<>();
        if (outputRows != null) {
            for (Map<String, Object> row : outputRows) {
                Object id = row.get("user_id");
                Object name = firstNonBlank(row.get("user_name"), row.get("username"), row.get("real_name"));
                if (id != null && name != null) {
                    names.put(String.valueOf(id), String.valueOf(name));
                }
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> copy = new java.util.LinkedHashMap<>(row);
            for (String key : List.of("create_by", "user_id")) {
                Object id = copy.get(key);
                if (id != null && names.containsKey(String.valueOf(id))) {
                    copy.put(key, names.get(String.valueOf(id)));
                }
            }
            out.add(copy);
        }
        return out;
    }

    private static Object firstNonBlank(Object... values) {
        for (Object v : values) {
            if (v != null && StringUtils.hasText(v.toString())) {
                return v;
            }
        }
        return null;
    }

    private Map<Long, ConversationSession> loadSessions(List<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, ConversationSession> map = new HashMap<>();
        for (ConversationSession session : sessionMapper.selectBatchIds(ids)) {
            map.put(session.getId(), session);
        }
        return map;
    }

    private String questionForAutoChart(String sessionKey, Long sessionId) {
        Object pending = harnessSessionService.findSlotsOrEmpty(sessionKey).get("plannerPendingQuestion");
        if (pending != null && StringUtils.hasText(pending.toString())) {
            return trimQuestion(pending.toString());
        }
        return latestUserQuestion(sessionId);
    }

    private String firstUserQuestion(Long sessionId) {
        ConversationMessage user = messageMapper.selectOne(new LambdaQueryWrapper<ConversationMessage>()
                .eq(ConversationMessage::getSessionId, sessionId)
                .eq(ConversationMessage::getRole, "user")
                .orderByAsc(ConversationMessage::getId)
                .last("LIMIT 1"));
        if (user == null || !StringUtils.hasText(user.getContent())) {
            return "";
        }
        return trimQuestion(user.getContent());
    }

    private String latestUserQuestion(Long sessionId) {
        ConversationMessage user = messageMapper.selectOne(new LambdaQueryWrapper<ConversationMessage>()
                .eq(ConversationMessage::getSessionId, sessionId)
                .eq(ConversationMessage::getRole, "user")
                .orderByDesc(ConversationMessage::getId)
                .last("LIMIT 1"));
        if (user == null || !StringUtils.hasText(user.getContent())) {
            return "";
        }
        return trimQuestion(user.getContent());
    }

    private static String trimQuestion(String raw) {
        String text = raw.trim().replaceAll("\\s+", " ");
        return text.length() > 80 ? text.substring(0, 80) + "…" : text;
    }

    private ChartSpec extractChart(String eventsJson) {
        if (!StringUtils.hasText(eventsJson)) {
            return null;
        }
        try {
            List<Map<String, Object>> events = objectMapper.readValue(eventsJson, new TypeReference<>() {});
            for (Map<String, Object> event : events) {
                if (!"chart_spec".equals(String.valueOf(event.get("type")))) {
                    continue;
                }
                Object payload = event.get("payload");
                if (!(payload instanceof Map<?, ?> map)) {
                    continue;
                }
                Object chart = map.get("chart");
                if (chart == null) {
                    chart = map;
                }
                return objectMapper.convertValue(chart, ChartSpec.class);
            }
        } catch (Exception ex) {
            log.warn("parse chart_spec failed: {}", ex.getMessage());
        }
        return null;
    }

    private Long activeDatasetId(String slotsJson) {
        if (!StringUtils.hasText(slotsJson)) {
            return null;
        }
        try {
            Map<String, Object> slots = objectMapper.readValue(slotsJson, new TypeReference<>() {});
            Object raw = slots.get("activeDatasetId");
            if (raw instanceof Number n) {
                return n.longValue();
            }
        } catch (Exception ignored) {
            return null;
        }
        return null;
    }

    private static void trim(ChartSpec chart) {
        if (chart.getData() != null && chart.getData().size() > 200) {
            chart.setData(new ArrayList<>(chart.getData().subList(0, 200)));
        }
    }
}
