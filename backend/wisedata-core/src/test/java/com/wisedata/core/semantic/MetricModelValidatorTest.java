package com.wisedata.core.semantic;

import com.wisedata.common.enums.MetricType;
import com.wisedata.common.enums.SemanticStatus;
import com.wisedata.common.exception.BizException;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.SemBindingMapper;
import com.wisedata.core.mapper.SemMetricMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MetricModelValidatorTest {

    @Mock
    private SemMetricMapper metricMapper;
    @Mock
    private SemBindingMapper bindingMapper;
    @Mock
    private MetricSourceEligibilityService sourceEligibilityService;

    @InjectMocks
    private MetricModelValidator validator;

    @Test
    void derivedRequiresPublishedBase() {
        SemMetric derived = new SemMetric();
        derived.setMetricType(MetricType.DERIVED.name());
        derived.setBaseMetricId(9L);
        when(metricMapper.selectById(9L)).thenReturn(null);
        assertThatThrownBy(() -> validator.validateForPublish(derived))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("尚未发布");
    }

    @Test
    void derivedPassesWhenBasePublished() {
        SemMetric derived = new SemMetric();
        derived.setMetricType(MetricType.DERIVED.name());
        derived.setBaseMetricId(9L);
        SemMetric base = new SemMetric();
        base.setId(9L);
        base.setStatus(SemanticStatus.PUBLISHED.name());
        when(metricMapper.selectById(9L)).thenReturn(base);
        validator.validateForPublish(derived);
    }
}