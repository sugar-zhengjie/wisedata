package com.wisedata.core.analytics;

import com.wisedata.core.analytics.graph.AskWorkflowGraphState;
import com.wisedata.core.config.AnalyticsProperties;
import com.wisedata.core.model.AiModelRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(MockitoExtension.class)
class AskPlanReflectionServiceTest {

    @Mock
    AiModelRegistry aiModelRegistry;
    @Mock
    FlywheelEventRecorder flywheelEventRecorder;
    @Mock
    AskLlmCallSupport askLlmCallSupport;

    AnalyticsProperties properties;
    AskPlanReflectionService service;

    @BeforeEach
    void setUp() {
        properties = new AnalyticsProperties();
        properties.setAskPlanReflectionEnabled(true);
        properties.setAskPlanReflectionLlm(false);
        service = new AskPlanReflectionService(properties, aiModelRegistry, flywheelEventRecorder, askLlmCallSupport);
    }

    @Test
    void ruleInsightDetectsUnknownColumn() {
        String note = AskPlanReflectionService.ruleInsight("Unknown column 'foo' in field list", "validate");
        assertThat(note).contains("catalog");
    }

    @Test
    void reflectBeforeReplanAppendsNotesAndFeedback() {
        AskWorkflowGraphState state = AskWorkflowGraphState.builder()
                .workQuestion("各中心不良事件数")
                .lastExecuteError("Unknown column 'center_name'")
                .build();
        service.reflectBeforeReplan(state);
        assertThat(state.getPlanReflectionNotes()).isNotEmpty();
        assertThat(state.getValidationFeedback()).contains("反思要点");
        assertThat(state.getValidationFeedback()).contains("SQL 执行失败");
    }

    @Test
    void formatReflectionBlockNumbersItems() {
        String block = AskPlanReflectionService.formatReflectionBlock(List.of("改 join", "改过滤"));
        assertThat(block).contains("1.").contains("2.");
    }
}