package com.wisedata.core.analytics;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.analytics.dto.AnalyticsExecution;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.entity.AnalyticsAskEvent;
import com.wisedata.core.mapper.AnalyticsAskEventMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class FlywheelEventRecorderTest {

    @Mock
    private AnalyticsAskEventMapper eventMapper;
    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();
    @InjectMocks
    private FlywheelEventRecorder recorder;

    @BeforeEach
    void project() {
        ProjectContextHolder.set(new ProjectContext(9L, "demo"));
    }

    @AfterEach
    void clear() {
        ProjectContextHolder.clear();
    }

    @Test
    void recordAskStoresHashNotFullQuestion() {
        AnalyticsQuery query = new AnalyticsQuery();
        query.setMetricCode("sales_amount");
        AnalyticsExecution execution = new AnalyticsExecution();
        execution.setSuccess(true);
        execution.setQuery(query);

        recorder.recordAsk("各区域销售额", execution, 120L, true);

        ArgumentCaptor<AnalyticsAskEvent> cap = ArgumentCaptor.forClass(AnalyticsAskEvent.class);
        verify(eventMapper).insert(cap.capture());
        AnalyticsAskEvent row = cap.getValue();
        assertThat(row.getProjectId()).isEqualTo(9L);
        assertThat(row.getQuestionLen()).isEqualTo("各区域销售额".length());
        assertThat(row.getQuestionHash()).isEqualTo(FlywheelEventRecorder.sha256("各区域销售额"));
        assertThat(row.getMetricCode()).isEqualTo("sales_amount");
        assertThat(row.getOutcome()).isEqualTo("SUCCESS");
    }
}