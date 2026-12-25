package com.wisedata.core.semantic;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.common.context.ProjectContext;
import com.wisedata.common.context.ProjectContextHolder;
import com.wisedata.core.entity.SemBinding;
import com.wisedata.core.entity.SemDimension;
import com.wisedata.core.entity.SemMetric;
import com.wisedata.core.mapper.SemBindingMapper;
import com.wisedata.core.mapper.SemDimensionMapper;
import com.wisedata.core.mapper.SemMetricMapper;
import com.wisedata.core.semantic.dto.DeriveMetricFromDimensionRequest;
import com.wisedata.core.semantic.dto.SemanticDeriveResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SemanticDeriveServiceTest {

  @Mock
  private SemDimensionMapper dimensionMapper;
  @Mock
  private SemMetricMapper metricMapper;
  @Mock
  private SemBindingMapper bindingMapper;
  @Mock
  private SemanticService semanticService;
  @Spy
  private ObjectMapper objectMapper = new ObjectMapper();

  @InjectMocks
  private SemanticDeriveService service;

  @BeforeEach
  void setProject() {
    ProjectContextHolder.set(new ProjectContext(1L, "test"));
  }

  @AfterEach
  void clearProject() {
    ProjectContextHolder.clear();
  }

  @Test
  void deriveFlagCountDistinctFromDimension() {
    SemDimension dim = new SemDimension();
    dim.setId(10L);
    dim.setProjectId(1L);
    dim.setCode("ds5_serious_flag");
    dim.setName("严重标志");
    dim.setSourceDatasetId(5L);
    when(dimensionMapper.selectById(10L)).thenReturn(dim);

    SemBinding binding = new SemBinding();
    binding.setDatasetId(5L);
    binding.setColumnName("serious_flag");
    when(bindingMapper.selectList(any())).thenReturn(List.of(binding));
    when(metricMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(0L);
    when(bindingMapper.selectCount(any(LambdaQueryWrapper.class))).thenReturn(0L);

    SemMetric saved = new SemMetric();
    saved.setId(99L);
    saved.setCode("sae_subjects");
    when(semanticService.saveMetricDraft(any())).thenAnswer(inv -> {
      SemMetric m = inv.getArgument(0);
      m.setId(99L);
      return m;
    });

    DeriveMetricFromDimensionRequest req = new DeriveMetricFromDimensionRequest();
    req.setTemplate("FLAG_COUNT_DISTINCT");
    req.setCode("sae_subjects");
    req.setName("SAE 受试者数");
    req.setGrainColumn("patient_id");
    req.setFlagValue("Y");

    SemanticDeriveResult result = service.deriveMetricFromDimension(10L, req);

    assertThat(result.getMetric()).isNotNull();
    ArgumentCaptor<SemMetric> cap = ArgumentCaptor.forClass(SemMetric.class);
    verify(semanticService).saveMetricDraft(cap.capture());
    SemMetric draft = cap.getValue();
    assertThat(draft.getFormula()).isEqualTo("COUNT(DISTINCT patient_id)");
    assertThat(draft.getModifierJson()).contains("serious_flag");
    assertThat(draft.getOrigin()).isEqualTo("DERIVED");
    assertThat(result.getSourceDimensionId()).isEqualTo(10L);
  }
}