package com.wisedata.core.analytics;

import com.wisedata.core.semantic.SemanticService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MetricAskClarifyServiceTest {

    @Mock
    SemanticService semanticService;

    @InjectMocks
    MetricAskClarifyService service;

    @Test
    void explainsPharmaQuestion1() {
        when(semanticService.listPublishedMetrics()).thenReturn(List.of());
        String q = "按**治疗臂**和**国家**，统计随机入组受试者人数、平均年龄与平均 BMI；仅包含已随机（`rand_date` 非空）的受试者。";
        String msg = service.formatUserMessage(q, List.of());
        assertThat(msg).contains("治疗臂", "国家");
        assertThat(msg).contains("随机入组");
        assertThat(msg).contains("平均年龄");
        assertThat(msg).contains("BMI");
        assertThat(msg).contains("rand_date");
        assertThat(msg).doesNotContain("一次查询一个指标");
        assertThat(msg).contains("维度");
        assertThat(parsedMeasureCount(msg)).isLessThanOrEqualTo(3);
    }

    private static int parsedMeasureCount(String msg) {
        return (int) msg.lines().filter(l -> l.contains("随机入组") || l.contains("平均年龄") || l.contains("BMI")).count();
    }
}