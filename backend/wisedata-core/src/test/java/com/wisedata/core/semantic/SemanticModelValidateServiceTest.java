package com.wisedata.core.semantic;

import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.mapper.SemDerivedDatasetMapper;
import com.wisedata.core.mapper.SemMetricMapper;
import com.wisedata.core.mapper.SemModelRunMapper;
import com.wisedata.core.semantic.osi.MetricDependencyService;
import com.wisedata.core.semantic.osi.SemanticModelValidateService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.wisedata.core.entity.SemModelRun;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SemanticModelValidateServiceTest {

    @Mock
    private SemMetricMapper metricMapper;
    @Mock
    private SemDerivedDatasetMapper derivedDatasetMapper;
    @Mock
    private MetricModelValidator metricModelValidator;
    @Mock
    private MetricDependencyService metricDependencyService;
    @Mock
    private SemModelRunMapper modelRunMapper;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private SemanticModelValidateService validateService;

    @BeforeEach
    void setProject() {
        ProjectContextHolder.set(new ProjectContext(1L, "test"));
        validateService = new SemanticModelValidateService(
                metricMapper, derivedDatasetMapper, metricModelValidator, metricDependencyService, modelRunMapper, objectMapper);
        doAnswer(inv -> {
            SemModelRun run = inv.getArgument(0);
            run.setId(1L);
            return 1;
        }).when(modelRunMapper).insert(any(SemModelRun.class));
    }

    @AfterEach
    void clearProject() {
        ProjectContextHolder.clear();
    }

    @Test
    void validateAll_emptyProject_ok() {
        when(metricMapper.selectList(any())).thenReturn(List.of());
        when(derivedDatasetMapper.selectList(any())).thenReturn(List.of());
        Map<String, Object> result = validateService.validate("all", null);
        assertThat(result.get("status")).isEqualTo("OK");
    }
}