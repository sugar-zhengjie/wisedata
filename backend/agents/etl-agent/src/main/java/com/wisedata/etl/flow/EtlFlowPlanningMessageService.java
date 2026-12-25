package com.wisedata.etl.flow;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.wisedata.core.entity.ConversationMessage;
import com.wisedata.core.entity.EtlFlow;
import com.wisedata.core.mapper.EtlFlowMapper;
import com.wisedata.harness.session.FlowAnalyticsQuerySlots;
import com.wisedata.harness.session.HarnessSessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class EtlFlowPlanningMessageService {

    private final EtlFlowMapper flowMapper;
    private final HarnessSessionService harnessSessionService;

    public void persist(Long flowId, String message) {
        if (flowId == null || !StringUtils.hasText(message)) {
            return;
        }
        String trimmed = message.trim();
        flowMapper.update(null, new LambdaUpdateWrapper<EtlFlow>()
                .eq(EtlFlow::getId, flowId)
                .set(EtlFlow::getLastPlanningMessage, trimmed)
                .set(EtlFlow::getUpdatedAt, LocalDateTime.now()));
    }

    public String resolve(EtlFlow flow) {
        if (flow == null) {
            return "";
        }
        if (StringUtils.hasText(flow.getLastPlanningMessage())) {
            return flow.getLastPlanningMessage().trim();
        }
        String fromSource = resolveFromSourceSession(flow);
        if (StringUtils.hasText(fromSource)) {
            return fromSource.trim();
        }
        String fromChat = resolveLastUserChatMessage(flow.getChatSessionKey());
        if (StringUtils.hasText(fromChat)) {
            return fromChat.trim();
        }
        return "";
    }

    private String resolveFromSourceSession(EtlFlow flow) {
        if (!StringUtils.hasText(flow.getSourceSessionKey()) || flow.getId() == null) {
            return "";
        }
        String sessionKey = flow.getSourceSessionKey();
        Map<String, Object> bound = FlowAnalyticsQuerySlots.get(
                harnessSessionService, sessionKey, flow.getId());
        if (bound != null && bound.get("question") != null) {
            return bound.get("question").toString();
        }
        Object pending = harnessSessionService.getSlots(sessionKey).get("plannerPendingQuestion");
        if (pending != null && StringUtils.hasText(pending.toString())) {
            return pending.toString();
        }
        return resolveLastUserChatMessage(sessionKey);
    }

    private String resolveLastUserChatMessage(String sessionKey) {
        if (!StringUtils.hasText(sessionKey)) {
            return "";
        }
        List<ConversationMessage> messages = harnessSessionService.listMessages(sessionKey);
        for (int i = messages.size() - 1; i >= 0; i--) {
            ConversationMessage m = messages.get(i);
            if ("user".equalsIgnoreCase(m.getRole()) && StringUtils.hasText(m.getContent())) {
                return m.getContent();
            }
        }
        return "";
    }
}