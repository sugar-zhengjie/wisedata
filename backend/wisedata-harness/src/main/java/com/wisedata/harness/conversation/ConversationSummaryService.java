package com.wisedata.harness.conversation;

import com.wisedata.core.entity.ConversationMessage;
import com.wisedata.core.model.AiModelRegistry;
import com.wisedata.harness.config.ConversationContextProperties;
import com.wisedata.harness.session.HarnessSessionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class ConversationSummaryService {

    private final HarnessSessionService sessionService;
    private final ConversationContextProperties properties;

    private final AiModelRegistry modelRegistry;

    /**
     * 在 persistTurn 之后调用：窗口外的历史压缩进 session slot，不删除 conversation_message。
     */
    public void maybeRefreshSummary(String sessionKey) {
        if (!properties.isEnabled() || !properties.isRollingSummaryEnabled()
                || !StringUtils.hasText(sessionKey)) {
            return;
        }
        List<ConversationMessage> all = sessionService.listMessages(sessionKey);
        int keep = properties.getRecentMessageLimit();
        int threshold = properties.getSummarizeAfterMessages();
        if (all.size() <= threshold || all.size() <= keep) {
            return;
        }
        int throughIndex = all.size() - keep - 1;
        if (throughIndex < 0) {
            return;
        }
        long throughId = all.get(throughIndex).getId();
        Map<String, Object> slots = sessionService.getSlots(sessionKey);
        long existingThrough = longSlot(slots.get(ConversationContextService.SLOT_SUMMARY_THROUGH_ID));
        if (existingThrough >= throughId) {
            return;
        }
        List<ConversationMessage> toCompress = all.subList(0, throughIndex + 1);
        String chunk = formatForSummary(toCompress);
        String prior = slots.get(ConversationContextService.SLOT_SUMMARY) != null
                ? String.valueOf(slots.get(ConversationContextService.SLOT_SUMMARY)) : "";
        String merged = summarizeWithLlm(prior, chunk);
        if (!StringUtils.hasText(merged)) {
            return;
        }
        Map<String, Object> patch = new HashMap<>();
        patch.put(ConversationContextService.SLOT_SUMMARY, merged);
        patch.put(ConversationContextService.SLOT_SUMMARY_THROUGH_ID, throughId);
        sessionService.mergeSlots(sessionKey, patch);
    }

    private String summarizeWithLlm(String priorSummary, String newTranscript) {
        try {
            ChatModel chat = modelRegistry.getChatModel();
            String system = """
                    你是企业对话归档助手。将「已有摘要」与「新增对话」合并为一段简洁中文摘要。
                    保留：业务口径、指标/维度/时间范围、已做决定、待澄清点。去掉寒暄。不超过 """
                    + properties.getSummaryMaxChars() + " 字。";
            String user = "【已有摘要】\n" + (StringUtils.hasText(priorSummary) ? priorSummary : "无")
                    + "\n\n【待压缩对话】\n" + newTranscript;
            var response = chat.call(new Prompt(List.of(new SystemMessage(system), new UserMessage(user))));
            String text = response.getResult().getOutput().getText();
            if (!StringUtils.hasText(text)) {
                return priorSummary;
            }
            text = text.trim();
            if (text.length() > properties.getSummaryMaxChars()) {
                text = text.substring(0, properties.getSummaryMaxChars());
            }
            return text;
        } catch (Exception e) {
            log.warn("conversation summary failed: {}", e.getMessage());
            if (StringUtils.hasText(priorSummary)) {
                return priorSummary;
            }
            return newTranscript.length() > properties.getSummaryMaxChars()
                    ? newTranscript.substring(0, properties.getSummaryMaxChars()) : newTranscript;
        }
    }

    private static String formatForSummary(List<ConversationMessage> messages) {
        StringBuilder sb = new StringBuilder();
        for (ConversationMessage m : messages) {
            sb.append(m.getRole()).append(": ").append(m.getContent()).append("\n");
        }
        return sb.toString();
    }

    private static long longSlot(Object v) {
        if (v instanceof Number n) {
            return n.longValue();
        }
        if (v != null) {
            try {
                return Long.parseLong(String.valueOf(v));
            } catch (NumberFormatException ignored) {
            }
        }
        return 0;
    }
}