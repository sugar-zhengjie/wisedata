package com.wisedata.harness.workflow;

import com.wisedata.core.entity.ConversationMessage;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ConversationChartProbeTest {

    @Test
    void chartOnlyCountsAfterLastUserMessage() {
        ConversationMessage u1 = msg("user", "q1", null);
        ConversationMessage a1 = msg("assistant", "ok", "[{\"type\":\"chart_spec\"}]");
        ConversationMessage u2 = msg("user", "q2", null);
        ConversationMessage a2 = msg("assistant", "clarify", "[{\"type\":\"clarification_required\"}]");

        assertThat(ConversationChartProbe.hasChartSinceLastUserMessage(List.of(u1, a1, u2, a2))).isFalse();
        assertThat(ConversationChartProbe.clarifySinceLastUserWithoutChart(List.of(u1, a1, u2, a2))).isTrue();
    }

    @Test
    void chartOnCurrentTurnDetected() {
        ConversationMessage u = msg("user", "q", null);
        ConversationMessage a = msg("assistant", "ok", "[{\"type\":\"chart_spec\"}]");
        assertThat(ConversationChartProbe.hasChartSinceLastUserMessage(List.of(u, a))).isTrue();
        assertThat(ConversationChartProbe.clarifySinceLastUserWithoutChart(List.of(u, a))).isFalse();
    }

    private static ConversationMessage msg(String role, String content, String eventsJson) {
        ConversationMessage m = new ConversationMessage();
        m.setRole(role);
        m.setContent(content);
        m.setEventsJson(eventsJson);
        return m;
    }
}