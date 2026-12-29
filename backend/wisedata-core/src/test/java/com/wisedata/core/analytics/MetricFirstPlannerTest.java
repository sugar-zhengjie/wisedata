package com.wisedata.core.analytics;

import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.analytics.dto.AskEvidencePack;
import com.wisedata.core.config.AnalyticsProperties;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class MetricFirstPlannerTest {

    @Test
    void prefersPublishedMetricWhenQuestionMentionsMetricName() {
        AnalyticsProperties props = new AnalyticsProperties();
        props.setAskMetricFirstEnabled(true);
        MetricFirstPlanner planner = new MetricFirstPlanner(props);
        AskEvidencePack pack = AskEvidencePack.builder()
                .metricHints(List.of(new AnalyticsSlotFiller.MetricHint(1L, "ae_cnt", "不良事件人数")))
                .build();
        AnalyticsQuery query = new AnalyticsQuery();
        query.setExploreQuery(true);
        query.setDatasetId(8L);

        AnalyticsQuery out = planner.apply(query, pack, "各治疗臂的不良事件人数");

        assertEquals("ae_cnt", out.getMetricCode());
        assertEquals(false, out.isExploreQuery());
        assertNull(out.getExploreSqlOverride());
    }

    @Test
    void skipsWhenDisabled() {
        AnalyticsProperties props = new AnalyticsProperties();
        props.setAskMetricFirstEnabled(false);
        MetricFirstPlanner planner = new MetricFirstPlanner(props);
        AnalyticsQuery query = new AnalyticsQuery();
        query.setExploreQuery(true);
        AskEvidencePack pack = AskEvidencePack.builder()
                .metricHints(List.of(new AnalyticsSlotFiller.MetricHint(1L, "ae_cnt", "不良事件人数")))
                .build();

        assertEquals(true, planner.apply(query, pack, "不良事件人数").isExploreQuery());
    }
}