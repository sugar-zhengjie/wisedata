package com.wisedata.harness.session;

import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.harness.bi.HarnessBiChartAutoSaveGate;
import com.wisedata.common.web.PageQuery;
import com.wisedata.common.web.PageResult;
import com.wisedata.core.persistence.MapperPage;
import com.wisedata.core.entity.BiReport;
import com.wisedata.core.entity.ConversationMessage;
import com.wisedata.core.entity.ConversationSession;
import com.wisedata.core.project.ProjectResourceGuard;
import com.wisedata.core.mapper.BiReportMapper;
import com.wisedata.core.mapper.ConversationMessageMapper;
import com.wisedata.core.mapper.ConversationSessionMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
public class HarnessSessionService {

    private final ConversationSessionMapper sessionMapper;
    private final ConversationMessageMapper messageMapper;
    private final BiReportMapper biReportMapper;
    private final ObjectMapper objectMapper;
    private final ConcurrentHashMap<String, Object> slotLocks = new ConcurrentHashMap<>();

    public ConversationSession createSession(String triggerBy) {
        ConversationSession session = new ConversationSession();
        session.setSessionKey(UUID.randomUUID().toString());
        session.setProjectId(ProjectContextHolder.requireProjectId());
        session.setTriggerBy(triggerBy != null ? triggerBy : "ui");
        session.setTitle("新会话");
        session.setSlotsJson("{}");
        session.setCreatedAt(LocalDateTime.now());
        session.setUpdatedAt(LocalDateTime.now());
        sessionMapper.insert(session);
        return session;
    }

    /**
     * 问数页会话列表：仅 ui 会话，且至少有一条消息。标题取第一条用户问题。
     */
    public List<ConversationSessionItem> listRecentUiSessions(int limit) {
        int n = Math.min(Math.max(limit, 1), 100);
        List<ConversationSession> sessions = sessionMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ConversationSession>()
                        .eq(ConversationSession::getProjectId, ProjectContextHolder.requireProjectId())
                        .and(w -> w.eq(ConversationSession::getTriggerBy, "ui")
                                .or()
                                .isNull(ConversationSession::getTriggerBy))
                        .orderByDesc(ConversationSession::getUpdatedAt)
                        .last("LIMIT " + n));
        return toSessionItems(sessions);
    }

    public PageResult<ConversationSessionItem> pageRecentUiSessions(PageQuery query) {
        PageResult<ConversationSession> page = MapperPage.select(sessionMapper,
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ConversationSession>()
                        .eq(ConversationSession::getProjectId, ProjectContextHolder.requireProjectId())
                        .and(w -> w.eq(ConversationSession::getTriggerBy, "ui")
                                .or()
                                .isNull(ConversationSession::getTriggerBy))
                        .orderByDesc(ConversationSession::getUpdatedAt), query);
        List<ConversationSessionItem> items = toSessionItems(page.getRecords());
        return PageResult.of(page.getTotal(), page.getPage(), page.getSize(), items);
    }

    private List<ConversationSessionItem> toSessionItems(List<ConversationSession> sessions) {
        if (sessions.isEmpty()) {
            return List.of();
        }
        List<Long> ids = sessions.stream().map(ConversationSession::getId).toList();
        List<ConversationMessage> messages = messageMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ConversationMessage>()
                        .in(ConversationMessage::getSessionId, ids)
                        .orderByAsc(ConversationMessage::getId));
        Map<Long, String> titles = new HashMap<>();
        Map<Long, Integer> counts = new HashMap<>();
        for (ConversationMessage m : messages) {
            counts.merge(m.getSessionId(), 1, Integer::sum);
            if ("user".equalsIgnoreCase(m.getRole())
                    && !titles.containsKey(m.getSessionId())
                    && m.getContent() != null
                    && !m.getContent().isBlank()) {
                titles.put(m.getSessionId(), summarizeTitle(m.getContent()));
            }
        }
        List<ConversationSessionItem> out = new ArrayList<>();
        for (ConversationSession s : sessions) {
            int count = counts.getOrDefault(s.getId(), 0);
            if (count == 0 && !StringUtils.hasText(s.getTitle())) {
                continue;
            }
            ConversationSessionItem item = toSessionItem(s, count, titles.get(s.getId()));
            out.add(item);
        }
        return out;
    }

    public ConversationSessionItem sessionItem(String sessionKey) {
        ConversationSession s = requireByKey(sessionKey);
        Long cnt = messageMapper.selectCount(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ConversationMessage>()
                        .eq(ConversationMessage::getSessionId, s.getId()));
        int count = cnt != null ? cnt.intValue() : 0;
        String firstUser = null;
        if (count > 0 && !StringUtils.hasText(s.getTitle())) {
            List<ConversationMessage> first = messageMapper.selectList(
                    new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ConversationMessage>()
                            .eq(ConversationMessage::getSessionId, s.getId())
                            .eq(ConversationMessage::getRole, "user")
                            .orderByAsc(ConversationMessage::getId)
                            .last("LIMIT 1"));
            if (!first.isEmpty() && first.getFirst().getContent() != null) {
                firstUser = summarizeTitle(first.getFirst().getContent());
            }
        }
        return toSessionItem(s, count, firstUser);
    }

    public ConversationSession renameSession(String sessionKey, String title) {
        ConversationSession session = requireByKey(sessionKey);
        String next = title != null ? title.trim() : "";
        if (!StringUtils.hasText(next)) {
            throw new com.wisedata.common.exception.BizException("会话名称不能为空");
        }
        if (next.length() > 256) {
            next = next.substring(0, 256);
        }
        session.setTitle(next);
        session.setUpdatedAt(LocalDateTime.now());
        sessionMapper.updateById(session);
        return session;
    }

    /**
     * 删除问数会话及聊天记录；关联 BI 报表按 sessionKey 一并移除。ETL 流程等仍保留。
     */
    public void deleteSession(String sessionKey) {
        ConversationSession session = requireByKey(sessionKey);
        Long sessionId = session.getId();
        messageMapper.delete(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ConversationMessage>()
                        .eq(ConversationMessage::getSessionId, sessionId));
        var reportDelete = new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<BiReport>()
                .eq(BiReport::getSessionKey, sessionKey);
        if (session.getProjectId() != null) {
            reportDelete.eq(BiReport::getProjectId, session.getProjectId());
        }
        biReportMapper.delete(reportDelete);
        sessionMapper.deleteById(sessionId);
    }

    private static ConversationSessionItem toSessionItem(ConversationSession s, int messageCount, String inferredFromFirstUser) {
        ConversationSessionItem item = new ConversationSessionItem();
        item.setSessionKey(s.getSessionKey());
        if (StringUtils.hasText(s.getTitle())) {
            item.setTitle(s.getTitle().trim());
        } else if (StringUtils.hasText(inferredFromFirstUser)) {
            item.setTitle(inferredFromFirstUser);
        } else {
            item.setTitle("问数会话");
        }
        item.setCreatedAt(s.getCreatedAt());
        item.setUpdatedAt(s.getUpdatedAt());
        item.setMessageCount(messageCount);
        return item;
    }

    public static String summarizeTitle(String text) {
        if (text == null) {
            return "问数会话";
        }
        String t = text.trim().replaceAll("\\s+", " ");
        if (t.isEmpty()) {
            return "问数会话";
        }
        return t.length() > 48 ? t.substring(0, 48) + "…" : t;
    }

    public ConversationSession findByKey(String sessionKey) {
        if (sessionKey == null || sessionKey.isBlank()) {
            return null;
        }
        return sessionMapper.selectOne(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ConversationSession>()
                        .eq(ConversationSession::getSessionKey, sessionKey));
    }

    public ConversationSession requireByKey(String sessionKey) {
        ConversationSession session = findByKey(sessionKey);
        if (session == null) {
            throw new com.wisedata.common.exception.BizException("session not found");
        }
        if (session.getProjectId() == null && ProjectContextHolder.get() != null) {
            session.setProjectId(ProjectContextHolder.requireProjectId());
            session.setUpdatedAt(LocalDateTime.now());
            sessionMapper.updateById(session);
        }
        if (ProjectContextHolder.get() != null) {
            ProjectResourceGuard.assertSameProject(session.getProjectId(), "问数会话");
        }
        return session;
    }

    public Map<String, Object> getSlots(String sessionKey) {
        ConversationSession session = requireByKey(sessionKey);
        return parseSlotsJson(session);
    }

    /**
     * 读取槽位；会话不存在时返回空 Map（ETL 预览等使用临时 sessionId 时不抛错）。
     */
    public Map<String, Object> findSlotsOrEmpty(String sessionKey) {
        if (sessionKey == null || sessionKey.isBlank()) {
            return new HashMap<>();
        }
        ConversationSession session = sessionMapper.selectOne(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ConversationSession>()
                        .eq(ConversationSession::getSessionKey, sessionKey));
        if (session == null) {
            return new HashMap<>();
        }
        if (ProjectContextHolder.get() != null) {
            ProjectResourceGuard.assertSameProject(session.getProjectId(), "问数会话");
        }
        return parseSlotsJson(session);
    }

    private Map<String, Object> parseSlotsJson(ConversationSession session) {
        try {
            if (session.getSlotsJson() == null || session.getSlotsJson().isBlank()) {
                return new HashMap<>();
            }
            return objectMapper.readValue(session.getSlotsJson(), new TypeReference<>() {});
        } catch (Exception e) {
            return new HashMap<>();
        }
    }

    /** 用户从 BI 报表页删除后写入，不校验当前项目，避免误绑 project 导致标记写不进去。 */
    public void dismissBiChart(String sessionKey) {
        if (sessionKey == null || sessionKey.isBlank()) {
            return;
        }
        ConversationSession session = sessionMapper.selectOne(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ConversationSession>()
                        .eq(ConversationSession::getSessionKey, sessionKey));
        if (session == null) {
            return;
        }
        Map<String, Object> slots = parseSlotsJson(session);
        slots.put(HarnessBiChartAutoSaveGate.SLOT_CHART_DISMISSED, true);
        try {
            session.setSlotsJson(objectMapper.writeValueAsString(slots));
            session.setUpdatedAt(LocalDateTime.now());
            sessionMapper.updateById(session);
        } catch (Exception e) {
            throw new com.wisedata.common.exception.BizException("failed to update slots");
        }
    }

    public void mergeSlots(String sessionKey, Map<String, Object> patch) {
        Object lock = slotLocks.computeIfAbsent(sessionKey, key -> new Object());
        synchronized (lock) {
            Map<String, Object> slots = getSlots(sessionKey);
            for (Map.Entry<String, Object> entry : patch.entrySet()) {
                if (entry.getValue() == null) {
                    slots.remove(entry.getKey());
                } else {
                    slots.put(entry.getKey(), entry.getValue());
                }
            }
            ConversationSession session = requireByKey(sessionKey);
            try {
                session.setSlotsJson(objectMapper.writeValueAsString(slots));
                session.setUpdatedAt(LocalDateTime.now());
                sessionMapper.updateById(session);
            } catch (Exception e) {
                throw new com.wisedata.common.exception.BizException("failed to update slots");
            }
        }
    }

    public void appendMessage(String sessionKey, String role, String content, String agentType, String eventsJson) {
        ConversationSession session = requireByKey(sessionKey);
        ConversationMessage msg = new ConversationMessage();
        msg.setSessionId(session.getId());
        msg.setRole(role);
        msg.setContent(content);
        msg.setAgentType(agentType);
        msg.setEventsJson(eventsJson);
        msg.setCreatedAt(LocalDateTime.now());
        messageMapper.insert(msg);
        if ("user".equalsIgnoreCase(role) && StringUtils.hasText(content)) {
            maybeAutoTitle(session, content);
        }
        session.setUpdatedAt(LocalDateTime.now());
        sessionMapper.updateById(session);
    }

    private void maybeAutoTitle(ConversationSession session, String userMessage) {
        String current = session.getTitle();
        if (StringUtils.hasText(current) && !"新会话".equals(current.trim())) {
            return;
        }
        session.setTitle(summarizeTitle(userMessage));
    }

    public List<ConversationMessage> listMessages(String sessionKey) {
        ConversationSession session = requireByKey(sessionKey);
        return messageMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ConversationMessage>()
                        .eq(ConversationMessage::getSessionId, session.getId())
                        .orderByAsc(ConversationMessage::getId));
    }
}