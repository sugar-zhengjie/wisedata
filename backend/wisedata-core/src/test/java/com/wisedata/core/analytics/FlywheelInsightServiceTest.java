package com.wisedata.core.analytics;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.config.FlywheelProperties;
import com.wisedata.core.entity.AnalyticsAskEvent;
import com.wisedata.core.entity.FlywheelInsight;
import com.wisedata.core.mapper.AnalyticsAskEventMapper;
import com.wisedata.core.mapper.FlywheelInsightMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FlywheelInsightServiceTest {

    @Mock
    private AnalyticsAskEventMapper eventMapper;
    @Mock
    private FlywheelInsightMapper insightMapper;
    @Spy
    private FlywheelProperties properties = new FlywheelProperties();
    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();
    @InjectMocks
    private FlywheelInsightService insightService;

    @BeforeEach
    void project() {
        ProjectContextHolder.set(new ProjectContext(1L, "demo"));
        properties.setTermGapRepeatThreshold(2);
        properties.setInsightWindowDays(7);
        properties.setDqBlockRepeatThreshold(100);
        properties.setNeedEtlCountThreshold(100);
    }

    @AfterEach
    void clear() {
        ProjectContextHolder.clear();
    }

    @Test
    void refreshCreatesTermGapWhenRepeatedClarify() {
        AnalyticsAskEvent e1 = event("CLARIFY", "abc");
        AnalyticsAskEvent e2 = event("CLARIFY", "abc");
        when(eventMapper.selectList(any())).thenReturn(List.of(e1, e2));
        when(insightMapper.selectOne(any())).thenReturn(null);

        Map<String, Object> out = insightService.refresh();
        assertThat(out.get("refreshed")).isEqualTo(1);
    }

    private static AnalyticsAskEvent event(String outcome, String hash) {
        AnalyticsAskEvent e = new AnalyticsAskEvent();
        e.setOutcome(outcome);
        e.setQuestionHash(hash);
        e.setProvenanceJson("{\"termHits\":[]}");
        e.setCreatedAt(LocalDateTime.now());
        return e;
    }
}