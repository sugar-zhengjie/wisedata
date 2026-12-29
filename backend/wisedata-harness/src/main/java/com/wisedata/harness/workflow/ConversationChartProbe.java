package com.wisedata.harness.workflow;

import com.wisedata.core.entity.ConversationMessage;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 判断会话消息里「当前这一轮用户问数」是否已有图表，避免把历史轮的 chart_spec 误当成 live Workflow 成功。
 */
public final class ConversationChartProbe {

    private ConversationChartProbe() {
    }

    public static boolean hasChartSinceLastUserMessage(List<ConversationMessage> messages) {
        int lastUser = indexOfLastUser(messages);
        if (lastUser < 0) {
            return false;
        }
        for (int i = lastUser + 1; i < messages.size(); i++) {
            if (containsEvent(messages.get(i), "chart_spec")) {
                return true;
            }
        }
        return false;
    }

    /** 最后一则用户消息之后，仅有澄清/失败、尚无 chart_spec（不应把历史图当本轮成功）。 */
    public static boolean clarifySinceLastUserWithoutChart(List<ConversationMessage> messages) {
        int lastUser = indexOfLastUser(messages);
        if (lastUser < 0) {
            return false;
        }
        boolean clarify = false;
        for (int i = lastUser + 1; i < messages.size(); i++) {
            ConversationMessage m = messages.get(i);
            if (containsEvent(m, "chart_spec")) {
                return false;
            }
            if (containsEvent(m, "clarification_required") || containsEvent(m, "prerequisites_required")) {
                clarify = true;
            }
        }
        return clarify;
    }

    private static int indexOfLastUser(List<ConversationMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            return -1;
        }
        for (int i = messages.size() - 1; i >= 0; i--) {
            if ("user".equalsIgnoreCase(messages.get(i).getRole())) {
                return i;
            }
        }
        return -1;
    }

    private static boolean containsEvent(ConversationMessage message, String type) {
        if (message == null || !StringUtils.hasText(type)) {
            return false;
        }
        String json = message.getEventsJson();
        return json != null && json.contains("\"" + type + "\"");
    }
}