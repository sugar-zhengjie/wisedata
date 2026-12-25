package com.wisedata.core.semantic;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.common.enums.MetricType;
import com.wisedata.core.entity.SemMetric;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(MockitoExtension.class)
class DerivedMetricResolverTest {

  @Mock
  private MetricModelValidator metricModelValidator;
  @Spy
  private ObjectMapper objectMapper = new ObjectMapper();

  @InjectMocks
  private DerivedMetricResolver resolver;

  @Test
  void atomicMetricAppliesModifierJson() {
    SemMetric atomic = new SemMetric();
    atomic.setMetricType(MetricType.ATOMIC.name());
    atomic.setModifierJson("[{\"column\":\"serious_flag\",\"op\":\"eq\",\"value\":\"Y\"}]");

    DerivedMetricResolver.ResolvedMetric resolved = resolver.resolve(atomic);
    assertThat(resolved.physicalMetric()).isSameAs(atomic);
    assertThat(resolved.modifierFilters()).hasSize(1);
    assertThat(resolved.modifierFilters().get(0).getColumn()).isEqualTo("serious_flag");
  }
}