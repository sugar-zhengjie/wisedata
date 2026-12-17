package com.wisedata.harness.session;

import com.wisedata.core.entity.ConversationMessage;
import com.wisedata.core.entity.ConversationSession;
import com.wisedata.core.mapper.ConversationMessageMapper;
import com.wisedata.core.mapper.ConversationSessionMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class HarnessSessionService {

    private final ConversationSessionMapper sessionMapper;
    private final ConversationMessageMapper messageMapper;
    private final ObjectMapper objectMapper;

    public ConversationSession createSession(String triggerBy) {
        ConversationSession session = new ConversationSession();
        session.setSessionKey(UUID.randomUUID().toString());
        session.setTriggerBy(triggerBy != null ? triggerBy : "ui");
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
                        .and(w -> w.eq(ConversationSession::getTriggerBy, "ui")
                                .or()
                                .isNull(ConversationSession::getTriggerBy))
                        .orderByDesc(ConversationSession::getUpdatedAt)
                        .last("LIMIT " + n));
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
                String text = m.getContent().trim().replaceAll("\\s+", " ");
                titles.put(m.getSessionId(), text.length() > 40 ? text.substring(0, 40) + "…" : text);
            }
        }
        List<ConversationSessionItem> out = new ArrayList<>();
        for (ConversationSession s : sessions) {
            int count = counts.getOrDefault(s.getId(), 0);
            if (count == 0) {
                continue;
            }
            ConversationSessionItem item = new ConversationSessionItem();
            item.setSessionKey(s.getSessionKey());
            item.setTitle(titles.getOrDefault(s.getId(), "问数会话"));
            item.setUpdatedAt(s.getUpdatedAt());
            item.setMessageCount(count);
            out.add(item);
        }
        return out;
    }

    public ConversationSession requireByKey(String sessionKey) {
        ConversationSession session = sessionMapper.selectOne(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ConversationSession>()
                        .eq(ConversationSession::getSessionKey, sessionKey));
        if (session == null) {
            throw new com.wisedata.common.exception.BizException("session not found");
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

    public void mergeSlots(String sessionKey, Map<String, Object> patch) {
        Map<String, Object> slots = getSlots(sessionKey);
        slots.putAll(patch);
        ConversationSession session = requireByKey(sessionKey);
        try {
            session.setSlotsJson(objectMapper.writeValueAsString(slots));
            session.setUpdatedAt(LocalDateTime.now());
            sessionMapper.updateById(session);
        } catch (Exception e) {
            throw new com.wisedata.common.exception.BizException("failed to update slots");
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
        session.setUpdatedAt(LocalDateTime.now());
        sessionMapper.updateById(session);
    }

    public List<ConversationMessage> listMessages(String sessionKey) {
        ConversationSession session = requireByKey(sessionKey);
        return messageMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ConversationMessage>()
                        .eq(ConversationMessage::getSessionId, session.getId())
                        .orderByAsc(ConversationMessage::getId));
    }
}