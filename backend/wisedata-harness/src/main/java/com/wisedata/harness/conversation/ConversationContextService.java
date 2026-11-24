package com.wisedata.harness.conversation;

import com.wisedata.core.entity.ConversationMessage;
import com.wisedata.harness.config.ConversationContextProperties;
import com.wisedata.harness.session.HarnessSessionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ConversationContextService {

    public static final String SLOT_SUMMARY = "conversationSummary";
    public static final String SLOT_SUMMARY_THROUGH_ID = "conversationSummaryThroughMessageId";

    private final HarnessSessionService sessionService;
    private final ConversationContextProperties properties;

    public ConversationWindow buildWindow(String sessionKey) {
        if (!properties.isEnabled() || !StringUtils.hasText(sessionKey)) {
            return ConversationWindow.empty();
        }
        List<ConversationMessage> all = sessionService.listMessages(sessionKey);
        Map<String, Object> slots = sessionService.getSlots(sessionKey);
        String summary = slotString(slots, SLOT_SUMMARY);
        int limit = Math.max(0, properties.getRecentMessageLimit());
        List<ConversationTurn> recent = new ArrayList<>();
        if (!all.isEmpty() && limit > 0) {
            int from = Math.max(0, all.size() - limit);
            for (ConversationMessage m : all.subList(from, all.size())) {
                recent.add(new ConversationTurn(m.getRole(), truncate(m.getContent(), 4000)));
            }
        }
        return new ConversationWindow(summary, recent);
    }

    /**
     * 混合检索用 query：摘要 + 近期用户话 + 本轮。
     */
    public String resolveRagQuery(String sessionKey, String currentUserMessage) {
        String current = currentUserMessage != null ? currentUserMessage.trim() : "";
        if (!properties.isEnabled() || !properties.isRagQueryExpansionEnabled()) {
            return current;
        }
        StringBuilder sb = new StringBuilder();
        Map<String, Object> slots = StringUtils.hasText(sessionKey) ? sessionService.getSlots(sessionKey) : Map.of();
        String summary = slotString(slots, SLOT_SUMMARY);
        if (StringUtils.hasText(summary)) {
            sb.append(summary).append("\n");
        }
        if (StringUtils.hasText(sessionKey)) {
            List<ConversationMessage> all = sessionService.listMessages(sessionKey);
            List<String> userLines = new ArrayList<>();
            for (int i = all.size() - 1; i >= 0 && userLines.size() < 2; i--) {
                ConversationMessage m = all.get(i);
                if ("user".equalsIgnoreCase(m.getRole()) && StringUtils.hasText(m.getContent())) {
                    userLines.add(m.getContent().trim());
                }
            }
            for (int i = userLines.size() - 1; i >= 0; i--) {
                sb.append(userLines.get(i)).append(" ");
            }
        }
        if (StringUtils.hasText(current)) {
            sb.append(current);
        }
        String q = sb.toString().trim();
        if (!StringUtils.hasText(q)) {
            return current;
        }
        return truncate(q, properties.getRagQueryMaxChars());
    }

    public long lastMessageId(String sessionKey) {
        if (!StringUtils.hasText(sessionKey)) {
            return 0;
        }
        List<ConversationMessage> all = sessionService.listMessages(sessionKey);
        return all.isEmpty() ? 0 : all.getLast().getId();
    }

    private static String slotString(Map<String, Object> slots, String key) {
        Object v = slots.get(key);
        return v != null ? String.valueOf(v) : null;
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        if (s.length() <= max) {
            return s;
        }
        return s.substring(0, max) + "…";
    }

    public record ConversationTurn(String role, String content) {}

    public record ConversationWindow(String compressedSummary, List<ConversationTurn> recentMessages) {
        static ConversationWindow empty() {
            return new ConversationWindow(null, List.of());
        }
    }
}