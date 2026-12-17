package com.wisedata.core.semantic;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.enums.MetricType;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.core.analytics.dto.AnalyticsFilter;
import com.wisedata.core.analytics.dto.AnalyticsQuery;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.SemMetricMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DerivedMetricResolverTest {

    @Mock
    private SemMetricMapper metricMapper;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private MetricModelValidator metricModelValidator;

    private DerivedMetricResolver resolver() {
        return new DerivedMetricResolver(metricModelValidator, objectMapper);
    }

    @Test
    void expandsDerivedToBaseAndAppliesModifiers() throws Exception {
        SemMetric base = new SemMetric();
        base.setId(1L);
        base.setCode("sales_amount");
        base.setStatus(SemanticStatus.PUBLISHED.name());
        base.setFormula("SUM(amount)");
        SemMetric derived = new SemMetric();
        derived.setId(2L);
        derived.setCode("sales_east");
        derived.setName("华东销售额");
        derived.setMetricType(MetricType.DERIVED.name());
        derived.setBaseMetricId(1L);
        derived.setTimePeriod("MONTH");
        derived.setModifierJson(objectMapper.writeValueAsString(List.of(filter("region", "华东"))));
        derived.setStatus(SemanticStatus.PUBLISHED.name());

        when(metricMapper.selectOne(org.mockito.ArgumentMatchers.any())).thenReturn(base);

        var resolved = resolver().resolve(derived);
        assertThat(resolved.physicalMetric().getCode()).isEqualTo("sales_amount");
        assertThat(resolved.timeGrain()).isEqualTo("month");

        AnalyticsQuery query = new AnalyticsQuery();
        resolver().applyToQuery(derived, resolved, query);
        assertThat(query.getMetricCode()).isEqualTo("sales_east");
        assertThat(query.getTimeGrain()).isEqualTo("month");
        assertThat(query.getFilters()).hasSize(1);
        assertThat(query.getFilters().getFirst().getValue()).isEqualTo("华东");
    }

    private static AnalyticsFilter filter(String column, String value) {
        AnalyticsFilter filter = new AnalyticsFilter();
        filter.setColumn(column);
        filter.setOp("eq");
        filter.setValue(value);
        return filter;
    }
}