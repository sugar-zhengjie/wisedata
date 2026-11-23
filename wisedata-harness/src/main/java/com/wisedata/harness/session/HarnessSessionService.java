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
    }

    public List<ConversationMessage> listMessages(String sessionKey) {
        ConversationSession session = requireByKey(sessionKey);
        return messageMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ConversationMessage>()
                        .eq(ConversationMessage::getSessionId, session.getId())
                        .orderByAsc(ConversationMessage::getId));
    }
}